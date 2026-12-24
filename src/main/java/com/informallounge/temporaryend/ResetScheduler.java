package com.informallounge.temporaryend;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.EnderDragon;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.HashSet;
import java.util.Set;

/** Checks every 15 s: resets when a scheduled reset time has passed, and warns before it. */
public final class ResetScheduler {
    private final TemporaryEndPlugin plugin;
    private final Set<Integer> warned = new HashSet<>();
    private ZonedDateTime warnedFor;
    private BukkitTask task, dragonTask;

    ResetScheduler(TemporaryEndPlugin plugin) { this.plugin = plugin; }

    /** Next automatic reset, or null if the schedule is "never". */
    public ZonedDateTime nextReset() {
        return plugin.settings().schedule().next(ZonedDateTime.now(plugin.settings().zone()));
    }

    /** "3 days, 4 hours" until the next reset, or the not-scheduled text. */
    public String timeLeft() {
        ZonedDateTime next = nextReset();
        if (next == null) return plugin.settings().text("not-scheduled");
        return Settings.human(Duration.between(ZonedDateTime.now(plugin.settings().zone()), next));
    }

    void start() {
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L * 10, 20L * 15);
        dragonTask = Bukkit.getScheduler().runTaskTimer(plugin, this::oneDragon, 20L * 5, 20L * 5);
    }

    void stop() {
        if (task != null) task.cancel();
        if (dragonTask != null) dragonTask.cancel();
    }

    /** Safety net: the temporary End should never have more than one live dragon. */
    private void oneDragon() {
        var w = plugin.temporary().world();
        if (w == null || w.getPlayers().isEmpty()) return;
        var dragons = w.getEntitiesByClass(EnderDragon.class).stream().filter(d -> !d.isDead()).toList();
        if (dragons.size() <= 1) return;
        var battle = w.getEnderDragonBattle();
        var keep = battle != null && battle.getEnderDragon() != null ? battle.getEnderDragon() : dragons.getFirst();
        int removed = 0;
        for (var d : dragons) if (!d.getUniqueId().equals(keep.getUniqueId())) { d.remove(); removed++; }
        plugin.getLogger().warning("Removed " + removed + " extra ender dragon(s) from " + w.getName());
    }

    private void tick() {
        Settings s = plugin.settings();
        TemporaryWorld tw = plugin.temporary();
        tw.adoptScheduleIfChanged();
        if (tw.world() != null && tw.resetDue()) {
            tw.resetNow("scheduled reset");
            return;
        }
        ZonedDateTime next = nextReset();
        if (next == null) return;
        ZonedDateTime now = ZonedDateTime.now(s.zone());
        long left = Duration.between(now, next).toMinutes();
        if (!next.equals(warnedFor)) {
            warned.clear();
            warnedFor = next;
            // don't fire warnings that are already past (after a restart, or a short schedule), and skip any
            // warning as long as the whole cycle: it would fire right after a reset ("resets in 1 hour" on an hourly schedule)
            ZonedDateTime cur = s.schedule().currentStart(now);
            long cycle = cur == null ? Long.MAX_VALUE : Duration.between(cur, next).toMinutes();
            for (int m : s.warningMinutes()) if (left < m - 1 || m >= cycle) warned.add(m);
        }
        for (int m : s.warningMinutes()) {
            if (left < m && warned.add(m)) {
                String msg = s.text("warning").replace("{time}", Settings.human(Duration.ofMinutes(m)));
                Bukkit.broadcast(Component.text(msg, NamedTextColor.GOLD));
            }
        }
    }
}
