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

    void send(Player p, String timeLeft) {
        Settings s = plugin.settings();
        SimpleForm form = SimpleForm.builder()
                .title(s.text("menu-title"))
                .content(s.text("bedrock-content").replace("{time}", timeLeft))
                .button(s.text("permanent-name"))
                .button(s.text("temporary-name"))
                .validResultHandler(r -> Bukkit.getScheduler().runTask(plugin, () -> plugin.menu().choose(p,
                        r.clickedButtonId() == 0 ? PortalMenu.Choice.PERMANENT : PortalMenu.Choice.TEMPORARY)))
                .closedOrInvalidResultHandler(() -> Bukkit.getScheduler().runTask(plugin, () -> plugin.menu().cancel(p)))
                .build();
        if (!api.sendForm(p.getUniqueId(), form)) {
            plugin.getLogger().warning("Could not send the form to " + p.getName());
            Bukkit.getScheduler().runTask(plugin, () -> plugin.menu().cancel(p));
        }
    }
}
