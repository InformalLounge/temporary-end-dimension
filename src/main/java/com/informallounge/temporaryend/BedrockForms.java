package com.informallounge.temporaryend;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.floodgate.api.FloodgateApi;

/** Only loaded when Floodgate is present. */
final class BedrockForms {
    private final TemporaryEndPlugin plugin;
    private final FloodgateApi api;

    BedrockForms(TemporaryEndPlugin plugin) {
        this.plugin = plugin;
        this.api = FloodgateApi.getInstance();
    }

    boolean isBedrock(Player p) { return api.isFloodgatePlayer(p.getUniqueId()); }

    /**
     * A Bedrock client drops a form that arrives during a loading screen (any world change) and Geyser
     * reports it as closed. A "close" that comes back this soon wasn't the player, so the form is sent again.
     */
    private static final long TOO_FAST_MS = 300;   // a dropped form comes back in ~100 ms; no one taps X that fast
    private static final int MAX_TRIES = 3;

    void send(Player p, String timeLeft) {
        send(p, timeLeft, 1);
    }

    private void send(Player p, String timeLeft, int attempt) {
        Settings s = plugin.settings();
        long sentAt = System.currentTimeMillis();
        SimpleForm form = SimpleForm.builder()
                .title(s.text("menu-title"))
                .content(s.text("bedrock-content").replace("{time}", timeLeft))
                .button(s.text("permanent-name"))
                .button(s.text("temporary-name"))
                .validResultHandler(r -> Bukkit.getScheduler().runTask(plugin, () -> plugin.menu().choose(p,
                        r.clickedButtonId() == 0 ? PortalMenu.Choice.PERMANENT : PortalMenu.Choice.TEMPORARY)))
                .closedOrInvalidResultHandler(() -> Bukkit.getScheduler().runTask(plugin, () -> {
                    boolean tooFast = System.currentTimeMillis() - sentAt < TOO_FAST_MS;
                    if (tooFast && attempt < MAX_TRIES && p.isOnline() && plugin.menu().isChoosing(p.getUniqueId())) {
                        plugin.getLogger().info("Bedrock form for " + p.getName() + " came back closed after "
                                + (System.currentTimeMillis() - sentAt) + " ms; sending it again (try " + (attempt + 1) + "/" + MAX_TRIES + ")");
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (p.isOnline() && plugin.menu().isChoosing(p.getUniqueId())) send(p, timeLeft, attempt + 1);
                        }, 20L);
                    } else {
                        plugin.menu().cancel(p);
                    }
                }))
                .build();
        if (!api.sendForm(p.getUniqueId(), form)) {
            plugin.getLogger().warning("Could not send the form to " + p.getName());
            Bukkit.getScheduler().runTask(plugin, () -> plugin.menu().cancel(p));
        }
    }
}
