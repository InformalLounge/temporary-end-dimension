package com.informallounge.temporaryend;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.ZonedDateTime;
import java.util.List;

public final class TemporaryEndPlugin extends JavaPlugin {
    private Settings settings;
    private TemporaryWorld temporary;
    private PortalMenu menu;
    private ResetScheduler scheduler;
    private WaitingRoom room;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        settings = new Settings(getConfig(), getLogger());
        scheduler = new ResetScheduler(this);
        temporary = new TemporaryWorld(this);
        temporary.startup();
        room = new WaitingRoom(this);
        room.startup();
        menu = new PortalMenu(this);
        Bukkit.getPluginManager().registerEvents(menu, this);
        Bukkit.getPluginManager().registerEvents(new WorldGuards(this), this);
        Bukkit.getPluginManager().registerEvents(room, this);
        scheduler.start();
    }

    @Override
    public void onDisable() {
        if (room != null) room.shutdown();
        if (scheduler != null) scheduler.stop();
    }

    public Settings settings() { return settings; }
    public TemporaryWorld temporary() { return temporary; }
    public PortalMenu menu() { return menu; }
    public ResetScheduler scheduler() { return scheduler; }
    public WaitingRoom room() { return room; }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase() : "status";
        switch (sub) {
            case "status" -> {
                var w = temporary.world();
                ZonedDateTime next = scheduler.nextReset();
                sender.sendMessage("TemporaryEnd: world=" + settings.worldName()
                        + " loaded=" + (w != null)
                        + " resets=" + (temporary.epoch() - 1)
                        + " seed=" + temporary.seed()
                        + " dragonBattle=" + (w != null && w.getEnderDragonBattle() != null)
                        + " uid=" + (w == null ? "-" : w.getUID())
                        + " players=" + (w == null ? 0 : w.getPlayers().size())
                        + " folder=" + (w == null ? "-" : w.getWorldFolder().getPath()));
                sender.sendMessage("Schedule: " + settings.schedule().describe()
                        + (next == null ? "" : "; next reset " + next.format(Schedule.START_FORMAT) + " " + next.getZone()
                        + " (in " + scheduler.timeLeft() + ")"));
            }
            case "reset" -> {
                if (args.length < 2 || !args[1].equalsIgnoreCase("confirm")) {
                    sender.sendMessage("This resets the Temporary End now. Run /" + label + " reset confirm");
                } else {
                    sender.sendMessage("Resetting the temporary End...");
                    boolean ok = temporary.resetNow("manual reset by " + sender.getName());
                    sender.sendMessage(ok ? "Reset done." : "Reset failed or postponed; see console.");
                }
            }
            case "reload" -> {
                reloadConfig();
                settings = new Settings(getConfig(), getLogger());
                temporary.adoptScheduleIfChanged();
                sender.sendMessage("TemporaryEnd config reloaded. Schedule: " + settings.schedule().describe()
                        + " (world-name changes need a restart).");
            }
            default -> sender.sendMessage("/" + label + " status | reset confirm | reload");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 ? List.of("status", "reset", "reload") : List.of();
    }
}
