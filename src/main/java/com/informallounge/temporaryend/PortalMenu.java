package com.informallounge.temporaryend;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Intercepts overworld End portals and asks which End to go to (Java chest menu / Bedrock form). */
public final class PortalMenu implements Listener {
    public enum Choice { PERMANENT, TEMPORARY }

    static final int SLOT_PERMANENT = 11, SLOT_TEMPORARY = 15;

    private final TemporaryEndPlugin plugin;
    private final Set<UUID> choosing = new HashSet<>();
    private final Set<UUID> declined = new HashSet<>();
    /** Players we just teleported: ignore their leftover portal triggers for a moment. */
    private final java.util.Map<UUID, Long> transit = new java.util.HashMap<>();
    private static final long TRANSIT_MS = 3000;
    private final BedrockForms bedrock;

    PortalMenu(TemporaryEndPlugin plugin) {
        this.plugin = plugin;
        BedrockForms b = null;
        if (Bukkit.getPluginManager().isPluginEnabled("floodgate")) {
            try {
                b = new BedrockForms(plugin);
                plugin.getLogger().info("Floodgate found: Bedrock players get a form.");
            } catch (Throwable t) {
                plugin.getLogger().warning("Floodgate API not usable (" + t + "); Bedrock players get the chest menu.");
            }
        }
        this.bedrock = b;
    }

    private static final class MenuHolder implements InventoryHolder {
        Inventory inv;
        boolean chosen;
        @Override public Inventory getInventory() { return inv; }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent e) {
        if (e.getCause() != TeleportCause.END_PORTAL) return;
        Player p = e.getPlayer();
        World from = e.getFrom().getWorld();
        TemporaryWorld mw = plugin.temporary();
        Long t = transit.get(p.getUniqueId());
        if (t != null) {
            if (System.currentTimeMillis() - t < TRANSIT_MS) { e.setCancelled(true); return; }
            transit.remove(p.getUniqueId());
        }

        if (mw.isTemporary(from)) {                  // exit portal of the temporary End
            e.setCancelled(true);
            transit.put(p.getUniqueId(), System.currentTimeMillis());
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline() && mw.isTemporary(p.getWorld())) p.teleport(mw.exitLocation(p), TeleportCause.END_PORTAL);
            });
            return;
        }
        if (from == null || from.getEnvironment() != World.Environment.NORMAL) return;  // permanent End exit: vanilla

        e.setCancelled(true);                      // fires every tick while standing in the portal
        UUID id = p.getUniqueId();
        if (choosing.contains(id) || declined.contains(id)) return;
        choosing.add(id);
        // Standing in the portal isn't safe (no floor; stronghold portals hang over lava), so wait in the
        // waiting room and come back to solid ground next to the portal if nothing is picked.
        Location origin = safeSpot(e.getFrom(), p);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) { choosing.remove(id); return; }
            if (plugin.room().enter(p, origin)) {
                // Bedrock shows a loading screen after a world change and drops forms sent during it.
                long delay = bedrock != null && bedrock.isBedrock(p) ? 30L : 2L;
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (choosing.contains(id) && plugin.room().isWaiting(id)) open(p);
                }, delay);
            } else {
                open(p);                           // no waiting room: the old way, menu at the portal
            }
        });
    }

    /**
     * Solid ground next to the portal: the top of the nearest End portal frame with room to stand.
     * Falls back to the player's bed or the world spawn.
     */
    private Location safeSpot(Location at, Player p) {
        Location best = null;
        double bestDist = Double.MAX_VALUE;
        for (int x = -3; x <= 3; x++)
            for (int y = -1; y <= 1; y++)
                for (int z = -3; z <= 3; z++) {
                    var b = at.clone().add(x, y, z).getBlock();
                    if (b.getType() != Material.END_PORTAL_FRAME) continue;
                    if (!b.getRelative(0, 1, 0).isPassable() || !b.getRelative(0, 2, 0).isPassable()) continue;
                    Location top = b.getLocation().add(0.5, 0.8125, 0.5);
                    double d = top.distanceSquared(at);
                    if (d < bestDist) { bestDist = d; best = top; }
                }
        if (best == null) return plugin.temporary().exitLocation(p);
        best.setYaw(at.getYaw());
        best.setPitch(at.getPitch());
        return best;
    }

    private void open(Player p) {
        if (!p.isOnline()) { choosing.remove(p.getUniqueId()); return; }
        if (bedrock != null && bedrock.isBedrock(p)) {
            bedrock.send(p, timeLeft());
        } else {
            openChest(p);
        }
    }

    String timeLeft() {
        return plugin.scheduler().timeLeft();
    }

    private void openChest(Player p) {
        Settings s = plugin.settings();
        MenuHolder h = new MenuHolder();
        Inventory inv = Bukkit.createInventory(h, 27, Component.text(s.text("menu-title")));
        h.inv = inv;
        ItemStack filler = item(Material.BLACK_STAINED_GLASS_PANE, Component.text(" "), List.of());
        for (int i = 0; i < 27; i++) inv.setItem(i, filler);
        inv.setItem(SLOT_PERMANENT, item(Material.END_STONE,
                Component.text(s.text("permanent-name"), NamedTextColor.YELLOW), lore(s.lines("permanent-lore"))));
        inv.setItem(SLOT_TEMPORARY, item(Material.DRAGON_HEAD,
                Component.text(s.text("temporary-name"), NamedTextColor.LIGHT_PURPLE), lore(s.lines("temporary-lore"))));
        p.openInventory(inv);
    }

    private List<Component> lore(List<String> lines) {
        String t = timeLeft();
        return lines.stream().map(l -> (Component) Component.text(l.replace("{time}", t), NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false)).toList();
    }

    private static ItemStack item(Material m, Component name, List<Component> lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(name.decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        it.setItemMeta(meta);
        return it;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof MenuHolder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || h.chosen) return;
        Choice c = switch (e.getRawSlot()) {
            case SLOT_PERMANENT -> Choice.PERMANENT;
            case SLOT_TEMPORARY -> Choice.TEMPORARY;
            default -> null;
        };
        if (c == null) return;
        h.chosen = true;
        Bukkit.getScheduler().runTask(plugin, () -> {
            p.closeInventory();
            choose(p, c);
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof MenuHolder) e.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof MenuHolder h) || h.chosen) return;
        if (e.getPlayer() instanceof Player p) cancel(p);
    }

    /** Menu closed without a choice: back next to the portal (or, without a waiting room, wait until they step out). */
    void cancel(Player p) {
        UUID id = p.getUniqueId();
        if (!choosing.remove(id)) return;
        if (plugin.room().isWaiting(id)) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (plugin.room().isWaiting(id) && p.isOnline()) plugin.room().sendBack(p, "cancelled");
            });
        } else {
            declined.add(id);
            p.sendMessage(Component.text(plugin.settings().text("cancelled"), NamedTextColor.GRAY));
        }
    }

    /** Time limit in the waiting room. */
    void timeout(Player p) {
        choosing.remove(p.getUniqueId());
        plugin.room().sendBack(p, "timed-out");
    }

    boolean isChoosing(UUID id) { return choosing.contains(id); }

    /** The player left the waiting room some other way: drop the pending choice. */
    void forget(UUID id) {
        choosing.remove(id);
    }

    /** Called on the main thread with the player's pick. */
    void choose(Player p, Choice c) {
        UUID id = p.getUniqueId();
        if (!choosing.remove(id) || !p.isOnline()) return;
        Settings s = plugin.settings();
        boolean waiting = plugin.room().isWaiting(id);
        if (!waiting && !nearPortal(p.getLocation())) {
            p.sendMessage(Component.text(s.text("too-far"), NamedTextColor.GRAY));
            return;
        }
        TemporaryWorld mw = plugin.temporary();
        World target;
        if (c == Choice.TEMPORARY) {
            target = mw.world();
            if (target == null || mw.resetting()) {
                if (waiting) {
                    plugin.room().sendBack(p, null);
                } else {
                    declined.add(id);
                }
                p.sendMessage(Component.text(s.text("resetting"), NamedTextColor.RED));
                return;
            }
        } else {
            target = Bukkit.getWorlds().stream()
                    .filter(w -> w.getEnvironment() == World.Environment.THE_END && !mw.isTemporary(w))
                    .findFirst().orElse(null);
            if (target == null) {
                plugin.getLogger().warning("No permanent End world loaded (allow-end off?)");
                if (waiting) plugin.room().sendBack(p, null);
                return;
            }
        }
        Location to = mw.arrival(target);
        transit.put(id, System.currentTimeMillis());
        if (!p.teleport(to, TeleportCause.END_PORTAL)) {
            transit.remove(id);
            plugin.getLogger().warning("Teleport of " + p.getName() + " to " + target.getName() + " was refused");
            if (waiting) plugin.room().sendBack(p, null);
            return;
        }
        if (waiting) plugin.room().leaving(p);
    }

    private static boolean nearPortal(Location l) {
        for (int x = -2; x <= 2; x++)
            for (int y = -1; y <= 1; y++)
                for (int z = -2; z <= 2; z++)
                    if (l.clone().add(x, y, z).getBlock().getType() == Material.END_PORTAL) return true;
        return false;
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        if (declined.isEmpty() || !declined.contains(id)) return;
        if (e.getTo().getBlock().getType() != Material.END_PORTAL) declined.remove(id);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        choosing.remove(e.getPlayer().getUniqueId());
        declined.remove(e.getPlayer().getUniqueId());
        transit.remove(e.getPlayer().getUniqueId());
    }
}
