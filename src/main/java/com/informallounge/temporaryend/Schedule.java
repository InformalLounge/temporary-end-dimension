package com.informallounge.temporaryend;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * When the temporary End resets: at {@code starting}, then every {@code every} after it
 * ("30 minutes", "6 hours", "3 days", "2 weeks", "1 month"), or never (manual resets only).
 * Days, weeks and months keep the same local time across daylight-saving changes.
 */
public final class Schedule {
    public enum Unit { MINUTES, HOURS, DAYS, WEEKS, MONTHS }

    static final DateTimeFormatter START_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final Unit unit;          // null = never
    private final int amount;
    private final ZonedDateTime anchor;

    private Schedule(Unit unit, int amount, ZonedDateTime anchor) {
        this.unit = unit;
        this.amount = amount;
        this.anchor = anchor;
    }

    public static Schedule never() { return new Schedule(null, 0, null); }

    /** @throws IllegalArgumentException with a message fit for the console */
    public static Schedule parse(String every, String starting, ZoneId zone) {
        String e = every == null ? "" : every.trim().toLowerCase(Locale.ROOT);
        if (e.isEmpty() || e.equals("never") || e.equals("off") || e.equals("manual")) return never();
        String[] parts = e.split("\\s+");
        if (parts.length != 2) throw new IllegalArgumentException("reset.every must look like \"1 month\" or \"never\", not \"" + every + "\"");
        int n;
        try {
            n = Integer.parseInt(parts[0]);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("reset.every: \"" + parts[0] + "\" is not a whole number");
        }
        if (n < 1) throw new IllegalArgumentException("reset.every must be at least 1");
        String u = parts[1].endsWith("s") ? parts[1].substring(0, parts[1].length() - 1) : parts[1];
        Unit unit = switch (u) {
            case "minute", "min" -> Unit.MINUTES;
            case "hour", "hr" -> Unit.HOURS;
            case "day" -> Unit.DAYS;
            case "week" -> Unit.WEEKS;
            case "month" -> Unit.MONTHS;
            default -> throw new IllegalArgumentException("reset.every: unknown unit \"" + parts[1]
                    + "\" (use minutes, hours, days, weeks or months)");
        };
        ZonedDateTime anchor;
        try {
            anchor = LocalDateTime.parse(starting.trim(), START_FORMAT).atZone(zone);
        } catch (Exception ex) {
            throw new IllegalArgumentException("reset.starting must look like \"2026-01-01 05:00\", not \"" + starting + "\"");
        }
        return new Schedule(unit, n, anchor);
    }

    public boolean isNever() { return unit == null; }

    /** Changes to this string mean the operator changed the schedule. */
    public String signature() {
        return unit == null ? "never" : amount + " " + unit + " from " + anchor.toOffsetDateTime() + " " + anchor.getZone();
    }

    /** Reset number n (0 = the starting time). */
    public ZonedDateTime start(long n) {
        long k = n * amount;
        return switch (unit) {
            case MINUTES -> anchor.plusMinutes(k);
            case HOURS -> anchor.plusHours(k);
            case DAYS -> anchor.plusDays(k);
            case WEEKS -> anchor.plusWeeks(k);
            case MONTHS -> anchor.plusMonths(k);
        };
    }

    /** The most recent reset time at or before now, or null if never / before the first one. */
    public ZonedDateTime currentStart(ZonedDateTime now) {
        if (unit == null || now.isBefore(anchor)) return null;
        long n = estimate(now);
        while (n > 0 && start(n).isAfter(now)) n--;
        while (!start(n + 1).isAfter(now)) n++;
        return start(n);
    }

    /** The next reset time after now, or null if never. */
    public ZonedDateTime next(ZonedDateTime now) {
        if (unit == null) return null;
        if (now.isBefore(anchor)) return anchor;
        ZonedDateTime cur = currentStart(now);
        long n = estimate(cur);
        while (!start(n).isAfter(now)) n++;
        return start(n);
    }

    private long estimate(ZonedDateTime t) {
        long n = switch (unit) {
            case MINUTES -> ChronoUnit.MINUTES.between(anchor, t) / amount;
            case HOURS -> ChronoUnit.HOURS.between(anchor, t) / amount;
            case DAYS -> ChronoUnit.DAYS.between(anchor, t) / amount;
            case WEEKS -> ChronoUnit.WEEKS.between(anchor, t) / amount;
            case MONTHS -> ChronoUnit.MONTHS.between(anchor, t) / amount;
        };
        return Math.max(0, n - 1);
    }

    /** "every 1 month from 2026-01-01 05:00 America/New_York" */
    public String describe() {
        if (unit == null) return "never (manual resets only)";
        String u = unit.name().toLowerCase(Locale.ROOT);
        if (amount == 1) u = u.substring(0, u.length() - 1);
        return "every " + amount + " " + u + " from "
                + anchor.format(START_FORMAT) + " " + anchor.getZone();
    }
}
