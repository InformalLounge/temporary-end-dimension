package com.informallounge.temporaryend;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.Random;
import java.util.logging.Level;
import java.util.stream.Stream;

/** Owns the temporary End world: create, load, reset, and safe arrival/exit locations. */
public final class TemporaryWorld {
    private final TemporaryEndPlugin plugin;
    private final File dataFile;
    private final Visitors visitors;
    // read from the async spawn-location event, so volatile
    private volatile World world;
    private volatile Location mainSpawn;
    private volatile int epoch;
    private volatile boolean resetting;
    private long seed;
    private Long lastCycle;          // start (epoch ms) of the schedule cycle this world belongs to
    private String scheduleSig;

    TemporaryWorld(TemporaryEndPlugin plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "data.yml");
        this.visitors = new Visitors(new File(plugin.getDataFolder(), "visitors.yml"), plugin.getLogger());
    }

    public World world() { return world; }
    public long seed() { return seed; }
    public int epoch() { return epoch; }
    public Long lastCycle() { return lastCycle; }
    public boolean resetting() { return resetting; }
    public Visitors visitors() { return visitors; }
    public Location mainSpawn() { return mainSpawn; }

    public boolean isTemporary(World w) { return w != null && world != null && w.getUID().equals(world.getUID()); }

    /** Called from onEnable. Resets first if a reset was missed while the server was off. */
    void startup() {
        YamlConfiguration d = YamlConfiguration.loadConfiguration(dataFile);
        seed = d.contains("seed") ? d.getLong("seed") : new Random().nextLong();
        epoch = d.getInt("epoch", 1);
        lastCycle = d.contains("last-cycle") ? d.getLong("last-cycle") : null;
        scheduleSig = d.getString("schedule", null);
        boolean due = d.getBoolean("pending-delete", false);

        if (!adoptScheduleIfChanged() && resetDue()) due = true;
        if (due) {
            plugin.getLogger().info("A reset is due; resetting " + plugin.settings().worldName() + " before it loads.");
            File folder;
            try {
                folder = expectedFolder().toFile();
            } catch (IOException ex) {
                folder = null;
            }
            if (folder != null && deleteFolder(folder)) {
                advanceEpoch();
            } else {
                plugin.getLogger().severe("Could not delete " + folder + "; loading the old world instead.");
            }
        }
        save(false);
        load();
        plugin.getLogger().info("Reset schedule: " + plugin.settings().schedule().describe());
    }

    private Long currentCycle() {
        Settings s = plugin.settings();
        ZonedDateTime cur = s.schedule().currentStart(ZonedDateTime.now(s.zone()));
        return cur == null ? null : cur.toInstant().toEpochMilli();
    }

    /** True if a scheduled reset time has passed since this world was made. */
    boolean resetDue() {
        Long cur = currentCycle();
        return cur != null && (lastCycle == null || cur > lastCycle);
    }

    /**
     * A new or changed schedule never triggers a reset by itself: the current world counts as this
     * cycle's world, and the next reset follows the new schedule. Returns true if it changed.
     */
    boolean adoptScheduleIfChanged() {
        String sig = plugin.settings().schedule().signature();
        if (sig.equals(scheduleSig)) return false;
        if (scheduleSig != null) {
            plugin.getLogger().info("Reset schedule changed to " + plugin.settings().schedule().describe()
                    + "; no reset now, the next one follows the new schedule.");
        }
        scheduleSig = sig;
        lastCycle = currentCycle();
        save(false);
        return true;
    }

    private void load() {
        mainSpawn = Bukkit.getWorlds().getFirst().getSpawnLocation();
        // keepSpawnLoaded(FALSE): no spawn-area chunk generation inside createWorld(). Those chunks would fire
        // ChunkPopulateEvent before WorldLoadEvent, and plugins that only learn about worlds from WorldLoadEvent
        // (DHSupport 0.14.0) throw on every one of them and then fail every 15 s until a restart.
        WorldCreator wc = new WorldCreator(plugin.settings().worldName())
                .environment(World.Environment.THE_END)
                .seed(seed)
                .keepSpawnLoaded(net.kyori.adventure.util.TriState.FALSE);
        world = wc.createWorld();
        if (world == null) {
            plugin.getLogger().severe("Failed to create/load " + plugin.settings().worldName());
            return;
        }
        world.save();   // writes data/paper/metadata.dat (the world UUID) now, not at the next autosave
        world.getChunkAt(100 >> 4, 0).addPluginChunkTicket(plugin);   // arrival platform: always loaded
        plugin.getLogger().info("Loaded " + world.getName() + " (epoch " + epoch + ", seed " + seed + ", folder "
                + world.getWorldFolder() + ", dragon battle " + (world.getEnderDragonBattle() != null) + ")");
    }

    private void advanceEpoch() {
        epoch++;
        Long cur = currentCycle();
        if (cur != null) lastCycle = cur;
        if (plugin.settings().newSeedEachReset()) seed = new Random().nextLong();
    }

    private void save(boolean pendingDelete) {
        YamlConfiguration d = new YamlConfiguration();
        d.set("seed", seed);
        d.set("epoch", epoch);
        d.set("last-cycle", lastCycle);
        d.set("schedule", scheduleSig);
        d.set("pending-delete", pendingDelete);
        try {
            plugin.getDataFolder().mkdirs();
            d.save(dataFile);
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Could not save " + dataFile, e);
        }
    }

    /** Live reset: evacuate, unload, delete, recreate. Returns false if it had to be postponed to next startup. */
    public boolean resetNow(String reason) {
        if (world == null || resetting) return false;
        resetting = true;
        try {
            plugin.getLogger().info("Resetting " + world.getName() + " (" + reason + ")");
            for (Player p : world.getPlayers()) {
                p.closeInventory();
                p.teleport(exitLocation(p), TeleportCause.PLUGIN);
                p.sendMessage(plugin.settings().text("evacuated"));
            }
            // The old dragon fight only takes players off its boss bar when it ticks, and an unloaded world never
            // ticks again: without this, everyone who was inside keeps a dead "Ender Dragon" bar on screen
            // (and sees two after going back in).
            var battle = world.getEnderDragonBattle();
            if (battle != null) battle.getBossBar().removeAll();
            File folder = world.getWorldFolder();
            if (!Bukkit.unloadWorld(world, false)) {
                plugin.getLogger().severe("Unload refused; the reset will run at the next startup.");
                save(true);
                return false;
            }
            world = null;
            if (!deleteFolder(folder)) {
                plugin.getLogger().severe("Delete failed; the reset will run at the next startup.");
                save(true);
                load();
                return false;
            }
            advanceEpoch();
            save(false);
            load();
            Bukkit.broadcast(net.kyori.adventure.text.Component.text(plugin.settings().text("reset-done"),
                    net.kyori.adventure.text.format.NamedTextColor.LIGHT_PURPLE));
            return world != null;
        } finally {
            resetting = false;
        }
    }

    /**
     * Paper 26.x keeps every dimension inside the main world: <level>/dimensions/minecraft/<name>.
     * This is the only folder we are ever allowed to delete.
     */
    Path expectedFolder() throws IOException {
        String name = plugin.settings().worldName();
        Path level = Bukkit.getWorldContainer().getCanonicalFile().toPath().resolve(Bukkit.getWorlds().getFirst().getName());
        return level.resolve("dimensions").resolve("minecraft").resolve(name);
    }

    private static final java.util.Set<String> VANILLA = java.util.Set.of("overworld", "the_nether", "the_end");

    /** Deletes the temporary End's dimension folder, refusing anything but exactly expectedFolder(). */
    private boolean deleteFolder(File folder) {
        try {
            String name = plugin.settings().worldName();
            if (!name.matches("[a-z0-9_]{3,32}") || VANILLA.contains(name)) {
                plugin.getLogger().severe("Refusing to delete: world-name '" + name + "' is not allowed");
                return false;
            }
            Path expected = expectedFolder();
            Path level = expected.getParent().getParent().getParent();
            if (!Files.isRegularFile(level.resolve("level.dat"))) {
                plugin.getLogger().severe("Refusing to delete: no level.dat in " + level);
                return false;
            }
            Path target = folder.getCanonicalFile().toPath();
            if (!target.equals(expected)) {
                plugin.getLogger().severe("Refusing to delete " + target + " (expected " + expected + ")");
                return false;
            }
            for (World w : Bukkit.getWorlds()) {
                if (w.getWorldFolder().getCanonicalFile().toPath().equals(target)) {
                    plugin.getLogger().severe("Refusing to delete " + target + ": world " + w.getName() + " is loaded from it");
                    return false;
                }
            }
            if (!Files.exists(target, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return true;
            if (Files.isSymbolicLink(target)) {
                plugin.getLogger().severe("Refusing to delete symlink " + target);
                return false;
            }
            try (Stream<Path> walk = Files.walk(target)) {
                for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
            }
            plugin.getLogger().info("Deleted " + target);
            return true;
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Delete of " + folder + " failed", e);
            return false;
        }
    }

    /** Same spot vanilla uses: (100, 49, 0) on a 5x5 obsidian platform with air above. */
    public Location arrival(World end) {
        int cx = 100, cy = 48, cz = 0;
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                for (int y = 0; y <= 3; y++) {
                    Block b = end.getBlockAt(cx + x, cy + y, cz + z);
                    Material want = y == 0 ? Material.OBSIDIAN : Material.AIR;
                    if (b.getType() != want) b.setType(want, false);
                }
            }
        }
        return new Location(end, cx + 0.5, cy + 1, cz + 0.5, 90f, 0f);
    }

    /** Where a player goes when leaving the temporary End: their bed/anchor, or the main world spawn. */
    public Location exitLocation(Player p) {
        Location r = null;
        try {
            r = p.getRespawnLocation();
        } catch (Throwable ignored) {
        }
        if (r != null && r.getWorld() != null && !isTemporary(r.getWorld())) return r;
        return Bukkit.getWorlds().getFirst().getSpawnLocation();
    }
}
