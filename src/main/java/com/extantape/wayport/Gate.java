package com.extantape.wayport;

import com.extantape.wayport.api.WayportApi;
import com.extantape.wayport.api.WayportApi.SendResult;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Level;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectTypeCategory;
import org.bukkit.scheduler.BukkitTask;

/**
 * Runs the countdowns. Each player has at most one. A countdown ends in exactly one way: a transfer,
 * or a cancel that tells the player why. Nothing about the player is changed unless the transfer happens.
 */
final class Gate implements Listener {
    /** How far a player can drift from where they stood, in blocks, before it counts as moving. */
    static final double MOVE_TOLERANCE = 0.1;

    // Sound cues, so the countdown can be followed without watching the action bar.
    private static final Sound TICK = Sound.sound(Key.key("block.note_block.hat"), Sound.Source.MASTER, 0.5f, 1.0f);
    private static final Sound SENDING = Sound.sound(Key.key("block.note_block.chime"), Sound.Source.MASTER, 0.7f, 1.5f);
    private static final Sound CANCELLED = Sound.sound(Key.key("block.note_block.bass"), Sound.Source.MASTER, 0.7f, 0.6f);

    private final JavaPlugin plugin;
    private final Settings settings;
    private final java.nio.file.Path pluginsDir;
    private long lastClosedLog;
    private String lastClosedReason = "";
    private final Map<UUID, Countdown> active = new HashMap<>();

    Gate(JavaPlugin plugin, Settings settings, java.nio.file.Path pluginsDir) {
        this.plugin = plugin;
        this.settings = settings;
        this.pluginsDir = pluginsDir;
    }

    private static final class Countdown {
        final UUID player;
        final Location start;
        BukkitTask task;
        int ticks;
        int secondsLeft;
        boolean checking;
        /** Started by standing in a portal, so it speaks of the portal and never of the command. */
        boolean portal;
        /** The permission this countdown was started under. The player must still hold it when it reaches zero. */
        String permission;

        Countdown(UUID player, Location start, int seconds) {
            this.player = player;
            this.start = start;
            this.secondsLeft = seconds;
        }
    }

    /** The command, for admins. */
    void request(Player player) {
        request(player, false);
    }

    /**
     * A countdown for this player: from the command, or (portal) from standing still in a portal or from another
     * plugin through the API. The caller has already checked the player's permission. Says what it did.
     */
    SendResult request(Player player, boolean portal) {
        if (settings.problem() != null) {
            // Ops get the reason, so they can fix it without reading the console.
            send(player, player.isOp() ? "not-set-up-admin" : "not-set-up");
            return SendResult.NOT_SET_UP;
        }
        if (active.containsKey(player.getUniqueId())) {
            if (!portal) send(player, "already-counting");
            return SendResult.ALREADY_COUNTING;
        }
        // A destination that needs a pass is closed unless one can be made: say so before anyone stands waiting.
        if (settings.pass().configured() && !passKey().usable()) {
            refuseClosed(passKey());
            send(player, "closed");
            return SendResult.CLOSED;
        }
        Countdown c = new Countdown(player.getUniqueId(), player.getLocation(), settings.countdownSeconds());
        c.portal = portal;
        c.permission = portal ? WayportPlugin.PERMISSION : WayportPlugin.ADMIN_PERMISSION;
        active.put(c.player, c);
        send(player, "starting", portal);
        actionBar(player, "countdown", c.secondsLeft, portal);
        play(player, TICK, 1.0f);
        c.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> tick(c), 1L, 1L);
        // Check the destination now too, so a player isn't kept waiting for a server that's down.
        ping(c, up -> {
            if (!up) end(c, "offline");
        });
        return SendResult.STARTED;
    }

    private void tick(Countdown c) {
        if (active.get(c.player) != c) {
            c.task.cancel();
            return;
        }
        Player player = Bukkit.getPlayer(c.player);
        if (player == null || !player.isOnline()) {
            end(c, null);
            return;
        }
        if (moved(c.start, player.getLocation())) {
            end(c, c.start.getWorld() == player.getWorld() ? "cancelled-moved" : "cancelled-teleported");
            return;
        }
        if (c.checking) return;
        if (++c.ticks % 20 != 0) return;
        c.secondsLeft--;
        if (c.secondsLeft > 0) {
            actionBar(player, "countdown", c.secondsLeft, c.portal);
            // The tick rises a little each second.
            play(player, TICK, 1.0f + 0.15f * (settings.countdownSeconds() - c.secondsLeft));
            return;
        }
        c.checking = true;
        actionBar(player, "checking", 0);
        ping(c, up -> {
            if (!up) {
                end(c, "offline");
                return;
            }
            Player p = Bukkit.getPlayer(c.player);
            if (p == null || !p.isOnline()) {
                end(c, null);
                return;
            }
            // Asked again at the last moment: a right taken away during the countdown keeps the player here.
            if (Api.decide(settings.problem() == null, p.hasPermission(c.permission)) != WayportApi.Access.ALLOWED) {
                end(c, "no-longer-open");
                return;
            }
            if (settings.pass().configured()) {
                // Read the key again now: it may have been removed or damaged during the countdown.
                Pass.Key key = passKey();
                if (!key.usable()) {
                    refuseClosed(key);
                    end(c, "closed");
                    return;
                }
                p.storeCookie(new org.bukkit.NamespacedKey(Pass.COOKIE_NAMESPACE, Pass.COOKIE_NAME), Pass.make(key.bytes(), p.getUniqueId(), settings.pass().server(), System.currentTimeMillis()));
            }
            stop(c);
            send(p, "sending");
            play(p, SENDING, 1.0f);
            plugin.getLogger().info(sendingLine(settings.pass().configured()));
            p.transfer(settings.host(), settings.port());
        });
    }

    /** The shared key file, read fresh each time so a replaced key takes effect without a restart. */
    Pass.Key passKey() {
        return Pass.readKey(pluginsDir.resolve(settings.pass().keyFile()));
    }

    /*
     * What Wayport writes to the server log about a trip. None of it names the player or gives the destination's
     * address: logs get copied, shared and backed up, and children play here.
     */
    static String sendingLine(boolean withPass) {
        return "Sending a player to the destination" + (withPass ? ", with an arrival pass." : ".");
    }

    static String closedLine(String problem) {
        return "Refused to send a player: the destination needs a pass, but " + problem + ". Nobody is sent until the shared key file is fixed.";
    }

    static String checkFailedLine() {
        return "Destination check failed: the destination didn't answer.";
    }

    /** Tells the admins why, at most once a minute for the same reason so a repeated command can't fill the log. Never includes the key or the player. */
    private void refuseClosed(Pass.Key key) {
        long now = System.currentTimeMillis();
        if (key.problem().equals(lastClosedReason) && now - lastClosedLog < 60_000) return;
        lastClosedLog = now;
        lastClosedReason = key.problem();
        plugin.getLogger().severe(closedLine(key.problem()));
    }

    static boolean moved(Location start, Location now) {
        if (start.getWorld() != now.getWorld()) return true;
        return start.distanceSquared(now) > MOVE_TOLERANCE * MOVE_TOLERANCE;
    }

    /** Pings off the main thread, then hands the answer back on it if the countdown is still running. */
    private void ping(Countdown c, Consumer<Boolean> then) {
        String host = settings.checkHost();
        int port = settings.checkPort();
        int timeout = settings.checkTimeoutMs();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean up = StatusPing.isUp(host, port, timeout);
            if (!up) plugin.getLogger().info(checkFailedLine());
            if (!plugin.isEnabled()) return;
            try {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (active.get(c.player) == c) then.accept(up);
                });
            } catch (RuntimeException _) {
                // The plugin was disabled in between: onDisable has already cancelled everything.
            }
        });
    }

    private void stop(Countdown c) {
        if (c.task != null) c.task.cancel();
        active.remove(c.player, c);
    }

    /** Ends a countdown without a transfer. messageKey null means say nothing. */
    private void end(Countdown c, String messageKey) {
        stop(c);
        Player player = Bukkit.getPlayer(c.player);
        if (player != null && player.isOnline()) {
            player.sendActionBar(Component.empty());
            if (messageKey != null) {
                send(player, messageKey, c.portal);
                play(player, CANCELLED, 1.0f);
            }
        }
    }

    private void cancel(Player player, String messageKey) {
        Countdown c = active.get(player.getUniqueId());
        if (c != null) end(c, messageKey);
    }

    /** Ends every countdown. Called when the plugin is disabled, for a reload or a stop. */
    void cancelAll() {
        for (Countdown c : List.copyOf(active.values())) {
            try {
                end(c, "cancelled-shutdown");
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.WARNING, "Couldn't tell a player their return was cancelled", e);
            }
        }
        active.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player) cancel(player, "cancelled-damaged");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEffect(EntityPotionEffectEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (event.getAction() != EntityPotionEffectEvent.Action.ADDED && event.getAction() != EntityPotionEffectEvent.Action.CHANGED) return;
        PotionEffect effect = event.getNewEffect();
        if (effect != null && effect.getType().getCategory() == PotionEffectTypeCategory.HARMFUL) {
            cancel(player, "cancelled-effect");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        cancel(event.getPlayer(), "cancelled-teleported");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        cancel(event.getPlayer(), "cancelled-damaged");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Countdown c = active.get(event.getPlayer().getUniqueId());
        if (c != null) stop(c);
    }

    private void play(Player player, Sound sound, float pitch) {
        if (settings.sounds()) player.playSound(Sound.sound(sound).pitch(pitch).build(), Sound.Emitter.self());
    }

    /** A plain line to one player, used by portals. */
    void tell(Player player, String key) {
        send(player, key);
    }

    /** A portal's own wording for this key when there is one, otherwise the usual. */
    private String keyFor(String key, boolean portal) {
        return portal && !settings.message(key + "-portal").isEmpty() ? key + "-portal" : key;
    }

    private void send(Player player, String key, boolean portal) {
        send(player, keyFor(key, portal));
    }

    private void actionBar(Player player, String key, int seconds, boolean portal) {
        actionBar(player, keyFor(key, portal), seconds);
    }

    private void send(Player player, String key) {
        String template = settings.message(key);
        if (!template.isEmpty()) player.sendMessage(render(template, settings.countdownSeconds()));
    }

    private void actionBar(Player player, String key, int seconds) {
        String template = settings.message(key);
        if (!template.isEmpty()) player.sendActionBar(render(template, seconds));
    }

    private Component render(String template, int seconds) {
        return MiniMessage.miniMessage().deserialize(template,
                Placeholder.parsed("destination", settings.destinationName()),
                Placeholder.unparsed("seconds", Integer.toString(seconds)),
                Placeholder.unparsed("command", "/" + settings.commandName()),
                Placeholder.unparsed("problem", settings.problem() == null ? "" : settings.problem()));
    }
}
