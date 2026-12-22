package com.informallounge.monthlyend;

import org.bukkit.configuration.file.FileConfiguration;

import java.time.Duration;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

public final class Settings {
    private final FileConfiguration c;
    private final ZoneId zone;

    Settings(FileConfiguration c) {
        this.c = c;
        ZoneId z;
        try {
            z = ZoneId.of(c.getString("timezone", "America/New_York"));
        } catch (Exception e) {
            z = ZoneId.of("America/New_York");
        }
        this.zone = z;
    }

    public String worldName() { return c.getString("world-name", "monthly_end"); }
    public ZoneId zone() { return zone; }
    public int resetHour() { return Math.max(0, Math.min(23, c.getInt("reset-hour", 5))); }
    public boolean newSeedEachReset() { return "new".equalsIgnoreCase(c.getString("seed-mode", "keep")); }

    public List<Integer> warningMinutes() {
        return c.getIntegerList("warnings-minutes").stream().filter(m -> m > 0).sorted((a, b) -> b - a).toList();
    }

    public Set<String> blockedCommands() {
        return c.getStringList("blocked-commands").stream().map(s -> s.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
    }

    public String text(String key) { return c.getString("text." + key, key); }
    public List<String> lines(String key) { return c.getStringList("text." + key); }

    /** "9 days, 4 hours" / "3 hours, 12 minutes" / "5 minutes" / "less than a minute". */
    public static String human(Duration d) {
        long mins = Math.max(0, d.toMinutes());
        long days = mins / 1440, hours = (mins % 1440) / 60, m = mins % 60;
        if (days > 0) return plural(days, "day") + (hours > 0 ? ", " + plural(hours, "hour") : "");
        if (hours > 0) return plural(hours, "hour") + (m > 0 ? ", " + plural(m, "minute") : "");
        if (m > 0) return plural(m, "minute");
        return "less than a minute";
    }

    private static String plural(long n, String unit) { return n + " " + unit + (n == 1 ? "" : "s"); }
}
