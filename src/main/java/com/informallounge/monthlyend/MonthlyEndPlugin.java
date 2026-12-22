package com.informallounge.monthlyend;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Duration;
import java.util.List;

public final class MonthlyEndPlugin extends JavaPlugin {
    private Settings settings;
    private MonthlyWorld monthly;
    private PortalMenu menu;
    private ResetScheduler scheduler;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        settings = new Settings(getConfig());
        monthly = new MonthlyWorld(this);
        monthly.startup();
        menu = new PortalMenu(this);
        Bukkit.getPluginManager().registerEvents(menu, this);
        Bukkit.getPluginManager().registerEvents(new WorldGuards(this), this);
        scheduler = new ResetScheduler(this);
        scheduler.start();
    }

    @Override
    public void onDisable() {
        if (scheduler != null) scheduler.stop();
    }

    public Settings settings() { return settings; }
    public MonthlyWorld monthly() { return monthly; }
    public PortalMenu menu() { return menu; }
    public ResetScheduler scheduler() { return scheduler; }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase() : "status";
        switch (sub) {
            case "status" -> {
                var w = monthly.world();
                sender.sendMessage("MonthlyEnd: world=" + settings.worldName()
                        + " loaded=" + (w != null)
                        + " epoch=" + monthly.epoch()
                        + " lastReset=" + monthly.lastResetMonth()
                        + " seed=" + monthly.seed()
                        + " dragonBattle=" + (w != null && w.getEnderDragonBattle() != null)
                        + " uid=" + (w == null ? "-" : w.getUID())
                        + " players=" + (w == null ? 0 : w.getPlayers().size())
                        + " folder=" + (w == null ? "-" : w.getWorldFolder().getPath())
                        + " nextReset=" + Settings.human(Duration.between(java.time.ZonedDateTime.now(settings.zone()),
                                scheduler.nextReset())));
            }
            case "reset" -> {
                if (args.length < 2 || !args[1].equalsIgnoreCase("confirm")) {
                    sender.sendMessage("This wipes the Monthly Reset End now. Run /monthlyend reset confirm");
                } else {
                    sender.sendMessage("Resetting the Monthly Reset End...");
                    boolean ok = monthly.resetNow("manual reset by " + sender.getName());
                    sender.sendMessage(ok ? "Reset done." : "Reset failed or postponed; see console.");
                }
            }
            case "reload" -> {
                reloadConfig();
                settings = new Settings(getConfig());
                sender.sendMessage("MonthlyEnd config reloaded (world name changes need a restart).");
            }
            default -> sender.sendMessage("/monthlyend status | reset confirm | reload");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 ? List.of("status", "reset", "reload") : List.of();
    }
}
