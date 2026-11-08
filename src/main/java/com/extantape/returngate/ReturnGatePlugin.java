package com.extantape.returngate;

import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class ReturnGatePlugin extends JavaPlugin {
    static final String PERMISSION = "returngate.use";

    private Gate gate;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Settings settings = Settings.from(getConfig());
        String problem = settings.problem();
        if (problem != null) {
            getLogger().warning("Not set up: " + problem + ". The command will refuse to run until config.yml is fixed and the server restarts.");
        }
        gate = new Gate(this, settings);
        getServer().getPluginManager().registerEvents(gate, this);

        BasicCommand command = new BasicCommand() {
            @Override
            public void execute(CommandSourceStack source, String[] args) {
                if (source.getExecutor() instanceof Player player && source.getSender() == player) {
                    gate.request(player);
                } else {
                    source.getSender().sendMessage(MiniMessage.miniMessage().deserialize(settings.message("players-only")));
                }
            }

            @Override
            public String permission() {
                return PERMISSION;
            }
        };
        registerCommand(settings.commandName(), "Return to another server after a short countdown.", settings.aliases(), command);
        getLogger().info("Command /" + settings.commandName()
                + (settings.aliases().isEmpty() ? "" : " (also /" + String.join(", /", settings.aliases()) + ")")
                + (problem == null ? " sends players to " + settings.host() + ":" + settings.port() : ""));
    }

    @Override
    public void onDisable() {
        if (gate != null) gate.cancelAll();
    }
}
