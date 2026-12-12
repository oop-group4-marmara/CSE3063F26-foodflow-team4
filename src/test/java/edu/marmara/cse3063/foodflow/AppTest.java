package edu.marmara.cse3063.foodflow;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

class AppTest
{
    private static final Clock SYSTEM = Clock.fixed(Instant.parse("2026-12-12T09:00:00Z"), ZoneOffset.UTC);

    @Test
    void withoutTheTimeOptionTheSystemClockIsUsed()
    {
        assertSame(SYSTEM, App.parseClock(new String[0], SYSTEM));
        assertSame(SYSTEM, App.parseClock(new String[]{"--other"}, SYSTEM));
    }

    @Test
    void timeOptionStartsTheClockAtTheGivenMoment()
    {
        Clock clock = App.parseClock(new String[]{"--time=2026-11-20T21:30"}, SYSTEM);

        assertEquals(LocalDateTime.of(2026, 11, 20, 21, 30), LocalDateTime.now(clock));
    }

    @Test
    void clockKeepsRunningFromTheGivenMoment()
    {
        Clock system = Clock.systemUTC();
        Clock clock = App.parseClock(new String[]{"--time=2026-11-20T21:30"}, system);

        LocalDateTime now = LocalDateTime.now(clock);
        assertFalse(now.isBefore(LocalDateTime.of(2026, 11, 20, 21, 30)));
        assertTrue(now.isBefore(LocalDateTime.of(2026, 11, 20, 21, 31)));
    }

    @Test
    void invalidTimeIsRefused()
    {
        assertThrows(IllegalArgumentException.class,
                () -> App.parseClock(new String[]{"--time=tomorrow"}, SYSTEM));
    }
}
