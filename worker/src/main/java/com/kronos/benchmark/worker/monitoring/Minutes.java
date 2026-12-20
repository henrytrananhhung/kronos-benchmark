package com.kronos.benchmark.worker.monitoring;

import com.kronos.benchmark.core.model.monitoring.LoadWindow;
import com.kronos.benchmark.core.model.run.LoadTiming;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Which minutes of Google belong to the load of one execution. Google has one value per minute, named by its end, and the
 * load neither starts nor ends on a full minute.
 *
 * @param measuredFrom start of the measured load, or of the whole load when nothing was measured
 * @param shown        the ends of the minutes for the charts: the load and a little around it, but no minute that belongs
 *                     to another execution instead
 */
record Minutes(Instant measuredFrom, Instant measuredTo, List<Instant> shown) {

    private static final Duration MINUTE = Duration.ofMinutes(1);
    private static final Duration AROUND = Duration.ofMinutes(2);

    static Minutes of(LoadWindow window, List<LoadWindow> all) {
        LoadTiming load = window.timing();
        Instant last = endOfMinute(load.loadEndedAt()).plus(AROUND);
        List<Instant> shown = new ArrayList<>();
        Instant first = load.loadStartedAt().truncatedTo(ChronoUnit.MINUTES).plus(MINUTE).minus(AROUND);
        for (Instant end = first; !end.isAfter(last); end = end.plus(MINUTE)) {
            Instant minute = end;
            if (overlaps(minute, load) || all.stream().noneMatch(other -> overlaps(minute, other.timing()))) {
                shown.add(minute);
            }
        }
        boolean measured = load.measuredFrom() != null;
        return new Minutes(measured ? load.measuredFrom() : load.loadStartedAt(),
                measured ? load.measuredTo() : load.loadEndedAt(), List.copyOf(shown));
    }

    private static Instant endOfMinute(Instant time) {
        Instant minute = time.truncatedTo(ChronoUnit.MINUTES);
        return minute.equals(time) ? minute : minute.plus(MINUTE);
    }

    private static boolean overlaps(Instant end, LoadTiming load) {
        return overlaps(end, load.loadStartedAt(), load.loadEndedAt());
    }

    private static boolean overlaps(Instant end, Instant from, Instant to) {
        return end.isAfter(from) && end.minus(MINUTE).isBefore(to);
    }

    /** Where a question to Google starts: with the beginning of the first minute that is shown. */
    Instant from() {
        return shown.getFirst().minus(MINUTE);
    }

    Instant to() {
        return shown.getLast();
    }

    /** Completely inside the measured load, so that nothing else dilutes it. */
    boolean isFull(Instant end) {
        return !end.minus(MINUTE).isBefore(measuredFrom) && !end.isAfter(measuredTo);
    }

    boolean touches(Instant end) {
        return overlaps(end, measuredFrom, measuredTo);
    }

    /** The middle of the minute, counted from the start of the measured load. */
    long second(Instant end) {
        return Duration.between(measuredFrom, end.minusSeconds(30)).toSeconds();
    }
}
