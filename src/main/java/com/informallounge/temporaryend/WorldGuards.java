package com.informallounge.temporaryend;

import io.papermc.paper.event.player.AsyncPlayerSpawnLocationEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps logins safe around resets. Paper remembers a player's world by its UUID, and a reset makes a
 * new world with a new UUID, so on its own Paper would drop such a player into the overworld at their
 * End coordinates. We track who is in the temporary End ourselves (Visitors) and pick the spawn spot.
 */
final class WorldGuards implements Listener {
    private final TemporaryEndPlugin plugin;
    private final Set<UUID> sentBack = ConcurrentHashMap.newKeySet();

    WorldGuards(TemporaryEndPlugin plugin) { this.plugin = plugin; }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChangedWorld(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        TemporaryWorld mw = plugin.temporary();
        boolean into = mw.isTemporary(p.getWorld());
        boolean outOf = mw.isTemporary(e.getFrom());
        if (into) mw.visitors().enter(p.getUniqueId(), mw.epoch());
        else if (outOf || mw.visitors().has(p.getUniqueId())) mw.visitors().leave(p.getUniqueId());
        if (into || outOf) p.saveData();   // keep Paper's player file in step with our list
    }

    /** Runs off the main thread, before the player is placed in a world. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onSpawnLocation(AsyncPlayerSpawnLocationEvent e) {
        UUID id = e.getConnection().getProfile().getId();
        TemporaryWorld mw = plugin.temporary();
        if (id == null) return;
        Integer epoch = mw.visitors().epoch(id);
        if (epoch == null) return;
        World w = mw.world();
        Location at = e.getSpawnLocation();
        if (w != null && epoch == mw.epoch() && !mw.resetting()) {
            // Same End they left: make sure they come back into it, even if Paper lost track of the world.
            if (at.getWorld() == null || !mw.isTemporary(at.getWorld())) {
                e.setSpawnLocation(new Location(w, at.getX(), at.getY(), at.getZ(), at.getYaw(), at.getPitch()));
            }
            return;
        }
        // The End they were in has been reset (or is resetting): start them at the main spawn instead.
        Location spawn = mw.mainSpawn();
        if (spawn != null) e.setSpawnLocation(spawn);
        sentBack.add(id);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        TemporaryWorld mw = plugin.temporary();
        if (sentBack.remove(p.getUniqueId())) {
            mw.visitors().leave(p.getUniqueId());
            Location bed = mw.exitLocation(p);           // bed/anchor if they have one
            if (!mw.isTemporary(bed.getWorld())) p.teleport(bed, TeleportCause.PLUGIN);
            Bukkit.getScheduler().runTaskLater(plugin, () ->
                    p.sendMessage(Component.text(plugin.settings().text("stale-login"), NamedTextColor.GOLD)), 20L);
        } else if (mw.isTemporary(p.getWorld())) {
            mw.visitors().enter(p.getUniqueId(), mw.epoch());
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        if (!plugin.temporary().isTemporary(e.getPlayer().getWorld())) return;
        String cmd = e.getMessage().substring(1).split(" ", 2)[0].toLowerCase(Locale.ROOT);
        int colon = cmd.indexOf(':');
        if (colon >= 0) cmd = cmd.substring(colon + 1);
        if (plugin.settings().blockedCommands().contains(cmd)) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(Component.text(plugin.settings().text("blocked-command"), NamedTextColor.RED));
        }
    }
}
