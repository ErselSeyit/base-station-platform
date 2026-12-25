package io.github.erselseyit.basestation.tmf.util;

import static io.github.erselseyit.basestation.tmf.util.RequestValues.flag;
import static io.github.erselseyit.basestation.tmf.util.RequestValues.oneOf;
import static io.github.erselseyit.basestation.tmf.util.RequestValues.text;
import static io.github.erselseyit.basestation.tmf.util.RequestValues.texts;
import static io.github.erselseyit.basestation.tmf.util.RequestValues.time;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.erselseyit.basestation.tmf.model.Alarm.AlarmState;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

class RequestValuesTest {

    @Test
    void text_TakesTextNumbersAndFlags() {
        assertEquals("fan", text("name", "fan"));
        assertEquals("42", text("name", 42));
        assertEquals("true", text("name", true));
        assertNull(text("name", null));
    }

    @Test
    void text_RefusesAnObject() {
        assertRefused("name must be text", () -> text("name", Map.of("a", "b")));
    }

    @Test
    void flag_TakesOnlyTrueOrFalse() {
        assertTrue(flag("isServiceEnabled", true));
        assertRefused("isServiceEnabled must be true or false", () -> flag("isServiceEnabled", "yes"));
        assertRefused("isServiceEnabled must be true or false", () -> flag("isServiceEnabled", null));
    }

    @Test
    void time_TakesAnIsoTime() {
        assertEquals(Instant.parse("2026-01-31T12:00:00Z"), time("startDate", "2026-01-31T12:00:00Z"));
        assertNull(time("startDate", null));
    }

    @Test
    void time_RefusesAnythingElse() {
        String why = "startDate must be a time such as 2026-01-31T12:00:00Z";
        assertRefused(why, () -> time("startDate", "tomorrow"));
        assertRefused(why, () -> time("startDate", 5));
    }

    @Test
    void texts_TakesAList() {
        assertEquals(List.of("a", "7"), texts("alarmIds", List.of("a", 7)));
    }

    @Test
    void texts_RefusesAnythingElse() {
        String why = "alarmIds must be a list of texts";
        assertRefused(why, () -> texts("alarmIds", null));
        assertRefused(why, () -> texts("alarmIds", "a"));
        assertRefused(why, () -> texts("alarmIds", Arrays.asList("a", null)));
    }

    @Test
    void oneOf_FindsTheKnownValue() {
        assertEquals(AlarmState.cleared, oneOf(AlarmState.class, "state", "cleared"));
    }

    @Test
    void oneOf_NamesTheKnownValues() {
        String why = "state must be one of [raised, updated, cleared, acknowledged]";
        assertRefused(why, () -> oneOf(AlarmState.class, "state", "gone"));
        assertRefused(why, () -> oneOf(AlarmState.class, "state", null));
        assertRefused(why, () -> oneOf(AlarmState.class, "state", 5));
    }

    private static void assertRefused(String why, Executable call) {
        assertEquals(why, assertThrows(IllegalArgumentException.class, call).getMessage());
    }
}
