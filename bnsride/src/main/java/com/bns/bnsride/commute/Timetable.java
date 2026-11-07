package com.bns.bnsride.commute;

import java.time.*;
import java.util.*;

public record Timetable(String stop, List<String> via, int seats, int detour, int waitMinutes,
                        int flex, int early, int late, boolean offer, List<Lecture> lectures,
                        List<LocalDate> skipped) {
    public record Lecture(int day, LocalTime start, LocalTime end) {}

    public void validate(boolean driver) {
        if (!Roads.STOPS.containsKey(stop == null ? "" : stop) || Roads.CAMPUS.equals(stop)
                || via == null || via.size() > 8 || via.stream().anyMatch(s -> s == null || !Roads.STOPS.containsKey(s) || Roads.CAMPUS.equals(s))
                || seats < 1 || seats > 8 || detour < 0 || detour > 90 || waitMinutes < 0 || waitMinutes > 180
                || flex < 0 || flex > 120 || early < 0 || early > 180 || late < 0 || late > 180 || offer && !driver
                || skipped == null || skipped.size() > 180 || skipped.stream().anyMatch(Objects::isNull)
                || lectures == null || lectures.isEmpty() || lectures.size() > 70)
            throw new IllegalArgumentException("Check the pickup point, timetable and commuting limits.");
        for (var l : lectures) {
            if (l == null || l.day < 1 || l.day > 7 || l.start == null || l.end == null || !l.end.isAfter(l.start))
                throw new IllegalArgumentException("Each lecture must end after it starts.");
        }
        var ordered = lectures.stream().sorted(Comparator.comparingInt(Lecture::day).thenComparing(Lecture::start)).toList();
        for (int i = 1; i < ordered.size(); i++) {
            var prev = ordered.get(i-1);
            var next = ordered.get(i);
            if (prev.day == next.day && prev.end.isAfter(next.start))
                throw new IllegalArgumentException("Two lectures overlap on the same day.");
        }
    }

    String routeKey() { return stop + "|" + new TreeSet<>(via) + "|" + detour; }

    Optional<LocalDateTime> boundary(LocalDate date, boolean inbound) {
        if (skipped.contains(date)) return Optional.empty();
        return lectures.stream().filter(l -> l.day == date.getDayOfWeek().getValue())
                .map(l -> inbound ? l.start : l.end)
                .reduce((a,b) -> (inbound == a.isBefore(b)) ? a : b).map(date::atTime);
    }
}
