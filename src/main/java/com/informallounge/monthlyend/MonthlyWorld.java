package com.informallounge.monthlyend;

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
import java.time.YearMonth;
import java.util.Comparator;
import java.util.Random;
import java.util.logging.Level;
import java.util.stream.Stream;

/** Owns the monthly End world: create, load, reset, and safe arrival/exit locations. */
public final class MonthlyWorld {
    private final MonthlyEndPlugin plugin;
    private final File dataFile;
    private final Visitors visitors;
    // read from the async spawn-location event, so volatile
    private volatile World world;
    private volatile Location mainSpawn;
    private volatile int epoch;
    private volatile boolean resetting;
    private long seed;
    private String lastResetMonth;

    MonthlyWorld(MonthlyEndPlugin plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "data.yml");
        this.visitors = new Visitors(new File(plugin.getDataFolder(), "visitors.yml"), plugin.getLogger());
    }

    public World world() { return world; }
    public long seed() { return seed; }
    public int epoch() { return epoch; }
    public String lastResetMonth() { return lastResetMonth; }
    public boolean resetting() { return resetting; }
    public Visitors visitors() { return visitors; }
    public Location mainSpawn() { return mainSpawn; }

    public boolean isMonthly(World w) { return w != null && world != null && w.getUID().equals(world.getUID()); }

    /** Called from onEnable. Resets first if a reset was missed while the server was off. */
    void startup() {
        YamlConfiguration d = YamlConfiguration.loadConfiguration(dataFile);
        seed = d.contains("seed") ? d.getLong("seed") : new Random().nextLong();
        epoch = d.getInt("epoch", 1);
        lastResetMonth = d.getString("last-reset-month", null);
        boolean pending = d.getBoolean("pending-delete", false);

        YearMonth due = ResetScheduler.currentCycle(plugin.settings());
        if (lastResetMonth == null) {
            lastResetMonth = due.toString();          // first install: this month's world is the fresh one
        } else if (pending || !lastResetMonth.equals(due.toString())) {
            plugin.getLogger().info("A reset is due (last " + lastResetMonth + ", now " + due + "); wiping before load.");
            File folder;
            try {
                folder = expectedFolder().toFile();
            } catch (IOException ex) {
                folder = null;
            }
            if (folder != null && deleteFolder(folder)) {
                advanceEpoch(due);
            } else {
                plugin.getLogger().severe("Could not delete " + folder + "; loading the old world instead.");
            }
        }
        save(false);
        load();
    }

    private void load() {
        mainSpawn = Bukkit.getWorlds().getFirst().getSpawnLocation();
        WorldCreator wc = new WorldCreator(plugin.settings().worldName())
                .environment(World.Environment.THE_END)
                .seed(seed);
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

    private void advanceEpoch(YearMonth month) {
        epoch++;
        lastResetMonth = month.toString();
        if (plugin.settings().newSeedEachReset()) seed = new Random().nextLong();
    }

    private void save(boolean pendingDelete) {
        YamlConfiguration d = new YamlConfiguration();
        d.set("seed", seed);
        d.set("epoch", epoch);
        d.set("last-reset-month", lastResetMonth);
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
            advanceEpoch(ResetScheduler.currentCycle(plugin.settings()));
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

    /** Deletes the monthly dimension folder, refusing anything but exactly expectedFolder(). */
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

    /** Where a player goes when leaving the monthly End: their bed/anchor, or the main world spawn. */
    public Location exitLocation(Player p) {
        Location r = null;
        try {
            r = p.getRespawnLocation();
        } catch (Throwable ignored) {
        }
        if (r != null && r.getWorld() != null && !isMonthly(r.getWorld())) return r;
        return Bukkit.getWorlds().getFirst().getSpawnLocation();
    }
}
