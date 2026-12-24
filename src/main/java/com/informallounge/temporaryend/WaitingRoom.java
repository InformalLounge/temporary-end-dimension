package com.informallounge.temporaryend;

import io.papermc.paper.event.player.AsyncPlayerSpawnLocationEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A small closed black box in its own empty world, where players wait while they pick an End.
 * Standing in an End portal is not safe (stronghold portals hang over lava, with a silverfish spawner
 * next to them), so the portal sends them here first. Every way out leads back to safe ground:
 * a choice sends them to that End; closing the menu, the time limit, a disconnect or a crash sends
 * them back to where they came from (the top of the nearest portal frame). Nobody can be hurt, build,
 * or arrive here any other way.
 */
final class WaitingRoom implements Listener {
    static final int TIME_LIMIT_SECONDS = 60;
    private static final int BX = 0, BY = 100, BZ = 0;   // floor block under the middle of the room

    private final TemporaryEndPlugin plugin;
    private final File file;
    /** Who is waiting, and where they go back to. Saved to waiting.yml, so a crash can't strand anyone. */
    private final Map<UUID, Location> origins = new ConcurrentHashMap<>();
    private final Map<UUID, BukkitTask> timers = new ConcurrentHashMap<>();
    /** Logins that were waiting when they left: sent back on join (filled by the async spawn event). */
    private final Map<UUID, Location> returning = new ConcurrentHashMap<>();
    private volatile World world;

    WaitingRoom(TemporaryEndPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "waiting.yml");
        load();
    }

    String worldName() { return plugin.settings().worldName() + "_waiting_room"; }

    boolean isRoom(World w) { return w != null && world != null && w.getUID().equals(world.getUID()); }

    boolean isWaiting(UUID id) { return origins.containsKey(id); }

    /** Called from onEnable. */
    void startup() {
        WorldCreator wc = new WorldCreator(worldName())
                .environment(World.Environment.NORMAL)
                .generator(new ChunkGenerator() { })      // nothing but air
                .generateStructures(false)
                .keepSpawnLoaded(net.kyori.adventure.util.TriState.FALSE);
        world = wc.createWorld();
        if (world == null) {
            plugin.getLogger().severe("Could not create the waiting room world " + worldName()
                    + "; players will stay at the portal while they choose.");
            return;
        }
        world.setDifficulty(Difficulty.PEACEFUL);
        // Nothing to see outside the box: the smallest view distance means few chunks to send, so the
        // loading screen after the teleport is short (Bedrock drops forms sent during it), and no empty
        // chunks get generated far around the room.
        world.setViewDistance(2);
        world.setSimulationDistance(2);
        world.setSendViewDistance(2);
        world.setSpawnLocation(BX, BY + 1, BZ);
        world.getChunkAt(BX >> 4, BZ >> 4).addPluginChunkTicket(plugin);
        build();
        plugin.getLogger().info("Waiting room ready in " + world.getName() + " (" + origins.size() + " waiting from before)");
    }

    /** A 3x3x3 room inside black concrete walls. Rebuilt on every start, so it can't wear down. */
    private void build() {
        for (int x = -2; x <= 2; x++)
            for (int y = -1; y <= 3; y++)
                for (int z = -2; z <= 2; z++) {
                    boolean shell = Math.abs(x) == 2 || Math.abs(z) == 2 || y == -1 || y == 3;
                    Block b = world.getBlockAt(BX + x, BY + 1 + y, BZ + z);
                    Material want = shell ? Material.BLACK_CONCRETE : Material.AIR;
                    if (b.getType() != want) b.setType(want, false);
                }
    }

    private Location inside() { return new Location(world, BX + 0.5, BY + 1, BZ + 0.5, 180f, 0f); }

    /** Moves the player into the room. False if there is no room (they stay where they are). */
    boolean enter(Player p, Location origin) {
        if (world == null) return false;
        UUID id = p.getUniqueId();
        origins.put(id, origin.clone());
        save();
        if (!p.teleport(inside(), TeleportCause.PLUGIN)) {
            origins.remove(id);
            save();
            return false;
        }
        BukkitTask old = timers.put(id, Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (isWaiting(id) && p.isOnline()) plugin.menu().timeout(p);
        }, TIME_LIMIT_SECONDS * 20L));
        if (old != null) old.cancel();
        return true;
    }

    /** The player picked an End: they leave the room without being sent back. */
    void leaving(Player p) {
        end(p.getUniqueId());
    }

    /** Back to where they came from, with a message (text key). */
    void sendBack(Player p, String textKey) {
        Location to = origins.get(p.getUniqueId());
        end(p.getUniqueId());
        if (to == null || to.getWorld() == null) to = plugin.temporary().exitLocation(p);
        p.closeInventory();
        p.teleport(to, TeleportCause.PLUGIN);
        if (textKey != null) p.sendMessage(Component.text(plugin.settings().text(textKey), NamedTextColor.GRAY));
    }

    private void end(UUID id) {
        BukkitTask t = timers.remove(id);
        if (t != null) t.cancel();
        if (origins.remove(id) != null) save();
    }

    /** On shutdown: nobody is saved inside the room. */
    void shutdown() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (isWaiting(p.getUniqueId()) || isRoom(p.getWorld())) sendBack(p, null);
        }
    }

    // ---- guards -------------------------------------------------------------------------------

    /** The room is only reachable through the portal (no /back, /tp, /home into it). */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (isRoom(e.getTo().getWorld()) && !isRoom(e.getFrom().getWorld()) && !isWaiting(e.getPlayer().getUniqueId())) {
            e.setCancelled(true);
        }
    }

    /** Left the room some other way (a command, an admin teleport): stop waiting, no menu left behind. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onChangedWorld(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        if (isRoom(e.getFrom()) && isWaiting(p.getUniqueId())) {
            end(p.getUniqueId());
            plugin.menu().forget(p.getUniqueId());
            p.closeInventory();
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (isRoom(e.getEntity().getWorld())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHunger(FoodLevelChangeEvent e) {
        if (isRoom(e.getEntity().getWorld())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (isRoom(e.getBlock().getWorld())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (isRoom(e.getBlock().getWorld())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (isRoom(e.getPlayer().getWorld())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        if (!isRoom(e.getPlayer().getWorld())) return;
        String cmd = e.getMessage().substring(1).split(" ", 2)[0].toLowerCase(Locale.ROOT);
        int colon = cmd.indexOf(':');
        if (colon >= 0) cmd = cmd.substring(colon + 1);
        if (plugin.settings().blockedCommands().contains(cmd)) e.setCancelled(true);
    }

    /** Runs off the main thread: anyone who left while waiting (or ended up in the room) starts back at their origin. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSpawnLocation(AsyncPlayerSpawnLocationEvent e) {
        UUID id = e.getConnection().getProfile().getId();
        if (id == null) return;
        Location origin = origins.get(id);
        Location at = e.getSpawnLocation();
        boolean inRoom = at.getWorld() != null && isRoom(at.getWorld());
        if (origin == null && !inRoom) return;
        Location to = origin != null && origin.getWorld() != null ? origin : plugin.temporary().mainSpawn();
        if (to != null) {
            e.setSpawnLocation(to);
            returning.put(id, to);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (returning.remove(p.getUniqueId()) != null || isWaiting(p.getUniqueId())) {
            end(p.getUniqueId());
            if (isRoom(p.getWorld())) p.teleport(plugin.temporary().exitLocation(p), TeleportCause.PLUGIN);
            Bukkit.getScheduler().runTaskLater(plugin, () ->
                    p.sendMessage(Component.text(plugin.settings().text("cancelled"), NamedTextColor.GRAY)), 20L);
        }
    }

    // ---- waiting.yml --------------------------------------------------------------------------

    private void load() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String k : y.getKeys(false)) {
            try {
                UUID id = UUID.fromString(k);
                World w = Bukkit.getWorld(UUID.fromString(y.getString(k + ".world", "")));
                if (w == null) continue;
                origins.put(id, new Location(w, y.getDouble(k + ".x"), y.getDouble(k + ".y"), y.getDouble(k + ".z"),
                        (float) y.getDouble(k + ".yaw"), (float) y.getDouble(k + ".pitch")));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private synchronized void save() {
        YamlConfiguration y = new YamlConfiguration();
        origins.forEach((id, l) -> {
            if (l.getWorld() == null) return;
            String k = id.toString();
            y.set(k + ".world", l.getWorld().getUID().toString());
            y.set(k + ".x", l.getX());
            y.set(k + ".y", l.getY());
            y.set(k + ".z", l.getZ());
            y.set(k + ".yaw", (double) l.getYaw());
            y.set(k + ".pitch", (double) l.getPitch());
        });
        try {
            file.getParentFile().mkdirs();
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save " + file + ": " + e);
        }
    }
}
