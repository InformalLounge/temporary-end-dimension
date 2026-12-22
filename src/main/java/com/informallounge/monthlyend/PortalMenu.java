package com.informallounge.monthlyend;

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

import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Intercepts overworld End portals and asks which End to go to (Java chest menu / Bedrock form). */
public final class PortalMenu implements Listener {
    public enum Choice { PERMANENT, MONTHLY }

    static final int SLOT_PERMANENT = 11, SLOT_MONTHLY = 15;

    private final MonthlyEndPlugin plugin;
    private final Set<UUID> choosing = new HashSet<>();
    private final Set<UUID> declined = new HashSet<>();
    /** Players we just teleported: ignore their leftover portal triggers for a moment. */
    private final java.util.Map<UUID, Long> transit = new java.util.HashMap<>();
    private static final long TRANSIT_MS = 3000;
    private final BedrockForms bedrock;

    PortalMenu(MonthlyEndPlugin plugin) {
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
        MonthlyWorld mw = plugin.monthly();
        Long t = transit.get(p.getUniqueId());
        if (t != null) {
            if (System.currentTimeMillis() - t < TRANSIT_MS) { e.setCancelled(true); return; }
            transit.remove(p.getUniqueId());
        }

        if (mw.isMonthly(from)) {                  // exit portal of the monthly End
            e.setCancelled(true);
            transit.put(p.getUniqueId(), System.currentTimeMillis());
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline() && mw.isMonthly(p.getWorld())) p.teleport(mw.exitLocation(p), TeleportCause.END_PORTAL);
            });
            return;
        }
        if (from == null || from.getEnvironment() != World.Environment.NORMAL) return;  // permanent End exit: vanilla

        e.setCancelled(true);                      // fires every tick while standing in the portal
        UUID id = p.getUniqueId();
        if (choosing.contains(id) || declined.contains(id)) return;
        choosing.add(id);
        Bukkit.getScheduler().runTask(plugin, () -> open(p));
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
        return Settings.human(Duration.between(ZonedDateTime.now(plugin.settings().zone()), plugin.scheduler().nextReset()));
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
        inv.setItem(SLOT_MONTHLY, item(Material.DRAGON_HEAD,
                Component.text(s.text("monthly-name"), NamedTextColor.LIGHT_PURPLE), lore(s.lines("monthly-lore"))));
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
            case SLOT_MONTHLY -> Choice.MONTHLY;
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

    /** Menu closed without a choice: don't reopen until the player steps out of the portal. */
    void cancel(Player p) {
        if (choosing.remove(p.getUniqueId())) {
            declined.add(p.getUniqueId());
            p.sendMessage(Component.text(plugin.settings().text("cancelled"), NamedTextColor.GRAY));
        }
    }

    /** Called on the main thread with the player's pick. */
    void choose(Player p, Choice c) {
        UUID id = p.getUniqueId();
        if (!choosing.remove(id) || !p.isOnline()) return;
        Settings s = plugin.settings();
        if (!nearPortal(p.getLocation())) {
            p.sendMessage(Component.text(s.text("too-far"), NamedTextColor.GRAY));
            return;
        }
        MonthlyWorld mw = plugin.monthly();
        World target;
        if (c == Choice.MONTHLY) {
            target = mw.world();
            if (target == null || mw.resetting()) {
                declined.add(id);
                p.sendMessage(Component.text(s.text("resetting"), NamedTextColor.RED));
                return;
            }
        } else {
            target = Bukkit.getWorlds().stream()
                    .filter(w -> w.getEnvironment() == World.Environment.THE_END && !mw.isMonthly(w))
                    .findFirst().orElse(null);
            if (target == null) {
                plugin.getLogger().warning("No permanent End world loaded (allow-end off?)");
                return;
            }
        }
        Location to = mw.arrival(target);
        transit.put(id, System.currentTimeMillis());
        if (!p.teleport(to, TeleportCause.END_PORTAL)) {
            transit.remove(id);
            plugin.getLogger().warning("Teleport of " + p.getName() + " to " + target.getName() + " was refused");
        }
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
