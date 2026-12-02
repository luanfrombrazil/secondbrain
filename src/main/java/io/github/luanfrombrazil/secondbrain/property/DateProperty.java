package io.github.luanfrombrazil.secondbrain.property;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A date of the card, such as an exam or a delivery (2.3.2). It is born with the fields of an
 * iCalendar event (RFC 5545), so it can become a VEVENT, or a Google Calendar event, without
 * losing anything. A card can have none, one or many.
 *
 * @param uid          UID: fixed at creation, it recognizes the same event on both sides
 * @param name         chosen by the user (prova, entrega, revisão); SUMMARY is "name · card"
 * @param start        DTSTART; for an all-day date only the day counts
 * @param end          DTEND, or null: then it lasts one day, or one hour with a time
 * @param allDay       DTSTART;VALUE=DATE: a date without a time
 * @param timeZone     TZID: the machine's zone at creation; null for an all-day date
 * @param recurrence   RRULE without the "RRULE:" prefix, or null
 * @param status       CONFIRMED, TENTATIVE or CANCELLED; the card's state never becomes this
 * @param lastModified LAST-MODIFIED: decides who wins a conflict
 * @param sequence     SEQUENCE: goes up each time the day or the time changes
 */
public record DateProperty(String uid, String name, String description, LocalDateTime start, LocalDateTime end,
                           boolean allDay, String timeZone, String recurrence, String status, Instant lastModified,
                           int sequence) implements Property {

    public static final String KIND = "date";
    public static final String CONFIRMED = "CONFIRMED";

    /** A new date on that day, all day long, as a drag to the calendar creates. */
    public static DateProperty onDay(String name, LocalDate day) {
        return new DateProperty(UUID.randomUUID().toString(), name, "", day.atStartOfDay(), null, true, null,
                null, CONFIRMED, now(), 0);
    }

    /** A new date at that day and time, in the machine's time zone. */
    public static DateProperty at(String name, LocalDate day, LocalTime time) {
        return new DateProperty(UUID.randomUUID().toString(), name, "", day.atTime(time), null, false,
                ZoneId.systemDefault().getId(), null, CONFIRMED, now(), 0);
    }

    /** A new date from one time to another on that day, as a drag on the week creates. */
    public static DateProperty between(String name, LocalDate day, LocalTime start, LocalTime end) {
        return at(name, day, start).withEnd(end);
    }

    /**
     * The time it ends on its own day, as the bottom edge of its block on the week sets; null
     * takes the end away. An end not after the start is ignored.
     */
    public DateProperty withEnd(LocalTime endTime) {
        if (allDay) {
            return this;
        }
        LocalDateTime newEnd = endTime == null || !endTime.isAfter(start.toLocalTime()) ? null : day().atTime(endTime);
        return new DateProperty(uid, name, description, start, newEnd, false, timeZone, recurrence, status,
                now(), sequence + 1);
    }

    /** The time it ends on its own day, or null when it has no end there. */
    public LocalTime endTime() {
        return allDay || end == null || !end.toLocalDate().equals(day()) ? null : end.toLocalTime();
    }

    public LocalDate day() {
        return start.toLocalDate();
    }

    /** The time, or null for an all-day date. */
    public LocalTime time() {
        return allDay ? null : start.toLocalTime();
    }

    /** The last day it covers: the end's day, or the start's when it has no end. */
    public LocalDate lastDay() {
        if (end == null) {
            return day();
        }
        // An all-day DTEND is exclusive in iCalendar, but here the end is the last day itself.
        return end.toLocalDate().isBefore(day()) ? day() : end.toLocalDate();
    }

    public DateProperty withName(String newName) {
        return new DateProperty(uid, newName, description, start, end, allDay, timeZone, recurrence, status,
                now(), sequence);
    }

    /**
     * Moves the date to another day, keeping its time and its length (5.7); the sequence goes up.
     */
    public DateProperty movedTo(LocalDate day) {
        long days = ChronoUnit.DAYS.between(day(), day);
        return new DateProperty(uid, name, description, start.plusDays(days), end == null ? null : end.plusDays(days),
                allDay, timeZone, recurrence, status, now(), sequence + 1);
    }

    /**
     * Gives the date a time, or takes it away with null, keeping its length.
     */
    public DateProperty withTime(LocalTime time) {
        if (time == null) {
            return new DateProperty(uid, name, description, day().atStartOfDay(),
                    end == null ? null : end.toLocalDate().atStartOfDay(), true, null, recurrence, status,
                    now(), sequence + 1);
        }
        LocalDateTime newStart = day().atTime(time);
        LocalDateTime newEnd = end == null || allDay ? null : newStart.plus(Duration.between(start, end));
        return new DateProperty(uid, name, description, newStart, newEnd, false,
                timeZone == null ? ZoneId.systemDefault().getId() : timeZone, recurrence, status, now(), sequence + 1);
    }

    public DateProperty withRecurrence(String rule) {
        return new DateProperty(uid, name, description, start, end, allDay, timeZone,
                rule == null || rule.isBlank() ? null : rule.strip(), status, now(), sequence + 1);
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.SECONDS);
    }

    static DateProperty fromData(Map<String, Object> data) {
        boolean allDay = !Boolean.FALSE.equals(data.get("allDay"));
        return new DateProperty(
                (String) data.getOrDefault("uid", UUID.randomUUID().toString()),
                (String) data.getOrDefault("name", ""),
                (String) data.getOrDefault("description", ""),
                parse((String) data.get("start")),
                data.get("end") == null ? null : parse((String) data.get("end")),
                allDay,
                (String) data.get("timeZone"),
                (String) data.get("recurrence"),
                (String) data.getOrDefault("status", CONFIRMED),
                data.get("lastModified") == null ? Instant.EPOCH : Instant.parse((String) data.get("lastModified")),
                data.get("sequence") instanceof Number n ? n.intValue() : 0);
    }

    /** A day ("2026-11-20") or a day with a time ("2026-11-20T14:00"). */
    private static LocalDateTime parse(String text) {
        return text.contains("T") ? LocalDateTime.parse(text) : LocalDate.parse(text).atStartOfDay();
    }

    private String format(LocalDateTime value) {
        return allDay ? value.toLocalDate().toString() : value.toString();
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Map<String, Object> toData() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", uid);
        data.put("name", name);
        if (description != null && !description.isEmpty()) {
            data.put("description", description);
        }
        data.put("start", format(start));
        if (end != null) {
            data.put("end", format(end));
        }
        data.put("allDay", allDay);
        if (timeZone != null) {
            data.put("timeZone", timeZone);
        }
        if (recurrence != null) {
            data.put("recurrence", recurrence);
        }
        data.put("status", status);
        data.put("lastModified", lastModified.toString());
        data.put("sequence", sequence);
        return data;
    }
}
