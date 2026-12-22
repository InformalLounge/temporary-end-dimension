package com.informallounge.monthlyend;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.HashSet;
import java.util.Set;

/** Checks every 30 s; warns before, and resets at reset-hour on the 1st. */
public final class ResetScheduler {
    private final MonthlyEndPlugin plugin;
    private final Set<Integer> warned = new HashSet<>();
    private ZonedDateTime warnedFor;
    private BukkitTask task, dragonTask;

    ResetScheduler(MonthlyEndPlugin plugin) { this.plugin = plugin; }

    /** The month whose world should exist right now (before reset-hour on the 1st it's still last month). */
    static YearMonth currentCycle(Settings s) {
        ZonedDateTime now = ZonedDateTime.now(s.zone());
        YearMonth ym = YearMonth.from(now);
        if (now.getDayOfMonth() == 1 && now.getHour() < s.resetHour()) ym = ym.minusMonths(1);
        return ym;
    }

    public ZonedDateTime nextReset() {
        Settings s = plugin.settings();
        YearMonth next = currentCycle(s).plusMonths(1);
        return next.atDay(1).atTime(s.resetHour(), 0).atZone(s.zone());
    }

    void start() {
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L * 10, 20L * 30);
        dragonTask = Bukkit.getScheduler().runTaskTimer(plugin, this::oneDragon, 20L * 5, 20L * 5);
    }

    void stop() {
        if (task != null) task.cancel();
        if (dragonTask != null) dragonTask.cancel();
    }

    /** Safety net: the monthly End should never have more than one live dragon. */
    private void oneDragon() {
        var w = plugin.monthly().world();
        if (w == null || w.getPlayers().isEmpty()) return;
        var dragons = w.getEntitiesByClass(org.bukkit.entity.EnderDragon.class).stream().filter(d -> !d.isDead()).toList();
        if (dragons.size() <= 1) return;
        var battle = w.getEnderDragonBattle();
        var keep = battle != null && battle.getEnderDragon() != null ? battle.getEnderDragon() : dragons.getFirst();
        int removed = 0;
        for (var d : dragons) if (!d.getUniqueId().equals(keep.getUniqueId())) { d.remove(); removed++; }
        plugin.getLogger().warning("Removed " + removed + " extra ender dragon(s) from " + w.getName());
    }

    private void tick() {
        Settings s = plugin.settings();
        MonthlyWorld mw = plugin.monthly();
        if (mw.world() != null && !currentCycle(s).toString().equals(mw.lastResetMonth())) {
            mw.resetNow("scheduled monthly reset");
            return;
        }
        ZonedDateTime next = nextReset();
        if (!next.equals(warnedFor)) {
            warned.clear();
            warnedFor = next;
            // don't fire every past warning at once after a restart: mark the already-passed ones as sent
            long left = Duration.between(ZonedDateTime.now(s.zone()), next).toMinutes();
            for (int m : s.warningMinutes()) if (left < m - 1) warned.add(m);
        }
        long left = Duration.between(ZonedDateTime.now(s.zone()), next).toMinutes();
        for (int m : s.warningMinutes()) {
            if (left < m && warned.add(m)) {
                String msg = s.text("warning").replace("{time}", Settings.human(Duration.ofMinutes(m)));
                Bukkit.broadcast(Component.text(msg, NamedTextColor.GOLD));
            }
        }
    }
}
