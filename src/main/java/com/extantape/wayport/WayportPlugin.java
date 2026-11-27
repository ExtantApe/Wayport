package com.extantape.wayport;

import com.extantape.wayport.api.WayportApi;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.plugin.java.JavaPlugin;

public final class WayportPlugin extends JavaPlugin {
    static final String PERMISSION = "wayport.use";

    static final String ADMIN_PERMISSION = "wayport.admin";

    private Gate gate;
    private Portals portals;

    private static net.kyori.adventure.text.minimessage.tag.resolver.TagResolver[] portalTags(PortalSpec p) {
        return new net.kyori.adventure.text.minimessage.tag.resolver.TagResolver[] {
            Placeholder.unparsed("id", p.id()),
            Placeholder.unparsed("x", Long.toString(Math.round(Math.floor(p.x())))),
            Placeholder.unparsed("y", Long.toString(Math.round(Math.floor(p.y())))),
            Placeholder.unparsed("z", Long.toString(Math.round(Math.floor(p.z())))),
            Placeholder.unparsed("facing", p.facingName()),
        };
    }

    private static void say(CommandSender to, Settings settings, String key, net.kyori.adventure.text.minimessage.tag.resolver.TagResolver... tags) {
        String template = settings.message(key);
        if (template.isEmpty()) return;
        to.sendMessage(MiniMessage.miniMessage().deserialize(template, tags));
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Settings settings = Settings.from(getConfig());
        String problem = settings.problem();
        if (problem != null) {
            getLogger().warning("Not set up: " + problem + ". The command will refuse to run until config.yml is fixed and the server restarts.");
        }
        gate = new Gate(this, settings, getDataFolder().toPath().toAbsolutePath().getParent());
        getServer().getPluginManager().registerEvents(gate, this);

        portals = new Portals(this, settings, gate, getDataFolder().toPath());
        getServer().getPluginManager().registerEvents(portals, this);
        portals.start();

        // For other plugins (a gate, a sign, a menu): the player's own rights, never the caller's. See WayportApi.
        getServer().getServicesManager().register(WayportApi.class, new Api(settings, gate), this, org.bukkit.plugin.ServicePriority.Normal);

        BasicCommand command = new BasicCommand() {
            @Override
            public void execute(CommandSourceStack source, String[] args) {
                if (!(source.getExecutor() instanceof Player player && source.getSender() == player)) {
                    say(source.getSender(), settings, "players-only");
                    return;
                }
                String sub = args.length == 0 ? "go" : args[0].toLowerCase(java.util.Locale.ROOT);
                switch (sub) {
                    case "go" -> gate.request(player);
                    case "place" -> place(player);
                    case "remove" -> remove(player, args.length > 1 ? args[1] : null);
                    case "list" -> list(player);
                    default -> say(player, settings, "usage");
                }
            }

            @Override
            public java.util.Collection<String> suggest(CommandSourceStack source, String[] args) {
                if (args.length <= 1) return java.util.List.of("go", "place", "remove", "list");
                if (args.length == 2 && args[0].equalsIgnoreCase("remove")) return portals.all().stream().map(PortalSpec::id).toList();
                return java.util.List.of();
            }

            @Override
            public String permission() {
                return ADMIN_PERMISSION;
            }

            private void place(Player player) {
                if (problem != null) {
                    say(player, settings, "not-set-up-admin", Placeholder.unparsed("problem", problem));
                    return;
                }
                RayTraceResult hit = player.rayTraceBlocks(8);
                if (hit == null || hit.getHitBlock() == null || hit.getHitBlockFace() == null) {
                    say(player, settings, "portal-look-at-ground");
                    return;
                }
                // Stand it on the ground you look at, or beside the wall you look at, facing you.
                Block spot = hit.getHitBlock().getRelative(hit.getHitBlockFace());
                Location foot = new Location(spot.getWorld(), spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
                int facing = PortalSpec.facingTowardsViewer(player.getLocation().getYaw());
                PortalSpec made = portals.place(foot, facing);
                if (made == null) {
                    say(player, settings, "portal-cant-place", Placeholder.unparsed("max", Integer.toString(settings.maxPortals())));
                    return;
                }
                say(player, settings, "portal-placed", portalTags(made));
                getLogger().info("Portal " + made.id() + " placed at " + made.world() + " " + made.x() + " " + made.y() + " " + made.z() + " by an admin.");
            }

            private void remove(Player player, String id) {
                PortalSpec target = id != null ? portals.byId(id) : portals.nearest(player.getLocation(), 8);
                if (target == null) {
                    say(player, settings, id != null ? "portal-unknown" : "portal-none-near", Placeholder.unparsed("id", id == null ? "" : id));
                    return;
                }
                if (!portals.remove(target)) {
                    say(player, settings, "portal-cant-remove");
                    return;
                }
                say(player, settings, "portal-removed", portalTags(target));
                getLogger().info("Portal " + target.id() + " removed by an admin.");
            }

            private void list(Player player) {
                if (portals.count() == 0) {
                    say(player, settings, "portal-list-empty");
                    return;
                }
                for (PortalSpec p : portals.all()) say(player, settings, "portal-list-line", portalTags(p));
            }
        };
        if (problem == null && settings.pass().configured()) {
            Pass.Key key = gate.passKey();
            if (key.usable()) {
                getLogger().info("Players are sent with a pass for \"" + settings.pass().server() + "\".");
            } else {
                getLogger().severe("The destination needs a pass, but " + key.problem()
                        + ". Nobody will be sent until the shared key file is fixed.");
            }
        }
        registerCommand(settings.commandName(), "Admin command for the portal to another server: place, remove, list, or go.", settings.aliases(), command);
        getLogger().info("Command /" + settings.commandName()
                + (settings.aliases().isEmpty() ? "" : " (also /" + String.join(", /", settings.aliases()) + ")")
                + (problem == null ? " is ready, and the destination is set." : " is registered, but the destination isn't set up."));
    }

    @Override
    public void onDisable() {
        getServer().getServicesManager().unregisterAll(this); // nobody is handed an API whose plugin is off
        if (portals != null) portals.shutdown();
        if (gate != null) gate.cancelAll();
    }
}
