package edu.marmara.cse3063.foodflow.domain.models;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Map;
import java.util.Objects;

/**
 * Weekly opening hours of a restaurant (BR-10).
 *
 * <p>A day without an entry is closed all day. An interval whose end is earlier than its
 * start runs past midnight into the next day.
 */
// GRASP Information Expert: OpeningHours knows the schedule, so it answers "is it open?".
// SOLID SRP: this class changes only if the opening-hour rules change.
public class OpeningHours
{
    /**
     * One opening interval. The start is inclusive and the end is exclusive. Equal start
     * and end times describe an empty interval.
     *
     * @param start time the restaurant opens
     * @param end   time the restaurant closes, possibly on the next day
     */
    public record TimeRange(LocalTime start, LocalTime end)
    {
        /** Rejects missing times. */
        public TimeRange
        {
            Objects.requireNonNull(start, "start");
            Objects.requireNonNull(end, "end");
        }

        private boolean runsPastMidnight()
        {
            return end.isBefore(start);
        }

        private boolean coversOnStartDay(LocalTime time)
        {
            return !time.isBefore(start) && (runsPastMidnight() || time.isBefore(end));
        }

        private boolean coversOnNextDay(LocalTime time)
        {
            return runsPastMidnight() && time.isBefore(end);
        }
    }

    private final Map<DayOfWeek, TimeRange> schedule;

    /**
     * Creates opening hours from a weekly schedule.
     *
     * @param schedule interval for each day the restaurant opens; other days are left out
     */
    public OpeningHours(Map<DayOfWeek, TimeRange> schedule)
    {
        this.schedule = Map.copyOf(Objects.requireNonNull(schedule, "schedule"));
    }

    /**
     * Tells whether the restaurant is open at the clock's current moment.
     *
     * @param clock source of the current date and time
     * @return true if today's interval, or yesterday's past-midnight interval, covers now
     */
    public boolean isOpen(Clock clock)
    {
        LocalDateTime now = LocalDateTime.now(Objects.requireNonNull(clock, "clock"));
        DayOfWeek day = now.getDayOfWeek();
        LocalTime time = now.toLocalTime();

        TimeRange today = schedule.get(day);
        TimeRange yesterday = schedule.get(day.minus(1));
        return (today != null && today.coversOnStartDay(time))
                || (yesterday != null && yesterday.coversOnNextDay(time));
    }
}