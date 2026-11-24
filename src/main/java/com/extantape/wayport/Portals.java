package com.extantape.wayport;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Walk-in portals. A portal is a ring of display entities with a slow drift of particles inside it, and a label above.
 * It changes no block, can't be broken, and is not saved with the world: the entities are rebuilt from portals.yml
 * whenever their chunk is loaded.
 *
 * <p>Stepping into the walk-in space does nothing by itself. A player with {@code wayport.use} who then stands still
 * in it starts the same countdown the command does. A player without it is told, once per visit, that it isn't open to them.
 */
final class Portals implements Listener {
    /** Marks every entity this plugin makes, so an admin can find them with /tag. */
    static final String TAG = "wayport-portal";

    private final JavaPlugin plugin;
    private final Settings settings;
    private final Gate gate;
    private final Path file;
    private final List<PortalSpec> specs = new ArrayList<>();
    private final Map<String, List<Entity>> visuals = new HashMap<>();
    private final Map<UUID, Visit> visits = new HashMap<>();
    private int tick;

    /** One player's stay in one portal. A stay ends when they step out, and only then can another countdown start. */
    private static final class Visit {
        final String portal;
        final StillTracker still = new StillTracker();
        boolean started;
        Visit(String portal) {
            this.portal = portal;
        }
    }

    Portals(JavaPlugin plugin, Settings settings, Gate gate, Path dataFolder) {
        this.plugin = plugin;
        this.settings = settings;
        this.gate = gate;
        this.file = dataFolder.resolve("portals.yml");
        load();
    }

    void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::run, 20L, 2L);
    }

    // --- The list ------------------------------------------------------------------------------

    private void load() {
        if (!Files.isRegularFile(file)) return;
        try {
            int[] skipped = {0};
            specs.addAll(PortalSpec.read(Files.readString(file, StandardCharsets.UTF_8), skipped));
            if (skipped[0] > 0) plugin.getLogger().warning(skipped[0] + " entries in portals.yml couldn't be read and were skipped. They are dropped the next time a portal is placed or removed.");
            plugin.getLogger().info(specs.size() + " portal" + (specs.size() == 1 ? "" : "s") + " loaded.");
        } catch (IOException | org.bukkit.configuration.InvalidConfigurationException e) {
            plugin.getLogger().severe("portals.yml couldn't be read (" + e.getClass().getSimpleName() + "), so no portals are standing. Fix or move the file and restart. It isn't overwritten until a portal is placed.");
        }
    }

    private boolean save() {
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling("portals.yml.tmp");
            Files.writeString(tmp, PortalSpec.write(specs), StandardCharsets.UTF_8);
            Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (IOException e) {
            plugin.getLogger().severe("portals.yml couldn't be saved (" + e.getClass().getSimpleName() + ")");
            return false;
        }
    }

    int count() {
        return specs.size();
    }

    List<PortalSpec> all() {
        return List.copyOf(specs);
    }

    /** Adds a portal and builds it. Null if the list is full or can't be saved. */
    PortalSpec place(Location foot, int facing) {
        if (specs.size() >= settings.maxPortals()) return null;
        PortalSpec spec = new PortalSpec(PortalSpec.nextId(specs), foot.getWorld().getName(), foot.getX(), foot.getY(), foot.getZ(), facing);
        specs.add(spec);
        if (!save()) {
            specs.remove(spec);
            return null;
        }
        ensureBuilt(spec);
        return spec;
    }

    /** The portal whose foot is nearest to this point within {@code radius} blocks, or null. */
    PortalSpec nearest(Location at, double radius) {
        PortalSpec best = null;
        double bestD = radius * radius;
        for (PortalSpec p : specs) {
            if (!p.world().equals(at.getWorld().getName())) continue;
            double d = p.distanceSquared(at.getX(), at.getY(), at.getZ());
            if (d <= bestD) {
                best = p;
                bestD = d;
            }
        }
        return best;
    }

    PortalSpec byId(String id) {
        return specs.stream().filter(p -> p.id().equals(id)).findFirst().orElse(null);
    }

    boolean remove(PortalSpec spec) {
        if (!specs.remove(spec)) return false;
        discard(spec.id());
        visits.values().removeIf(v -> v.portal.equals(spec.id()));
        if (!save()) {
            specs.add(spec); // couldn't save: keep it, so what is standing matches the file
            ensureBuilt(spec);
            return false;
        }
        return true;
    }

    /** Takes every portal's entities away. Called when the plugin is disabled. */
    void shutdown() {
        for (String id : List.copyOf(visuals.keySet())) discard(id);
        visits.clear();
    }

    private void discard(String id) {
        List<Entity> list = visuals.remove(id);
        if (list != null) for (Entity e : list) if (e.isValid()) e.remove();
    }

    // --- Every tick or two -----------------------------------------------------------------------

    private void run() {
        tick += 2;
        if (tick % 20 == 0) for (PortalSpec s : specs) ensureBuilt(s);
        if (tick % 10 == 0 && settings.particles()) for (PortalSpec s : specs) drift(s);
        watchPlayers();
    }

    private void watchPlayers() {
        if (specs.isEmpty()) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            Location at = p.getLocation();
            PortalSpec in = null;
            if (p.getGameMode() != GameMode.SPECTATOR && !p.isDead()) {
                for (PortalSpec s : specs) {
                    if (s.world().equals(at.getWorld().getName()) && s.contains(at.getX(), at.getY(), at.getZ())) {
                        in = s;
                        break;
                    }
                }
            }
            Visit v = visits.get(p.getUniqueId());
            if (in == null) {
                if (v != null) visits.remove(p.getUniqueId());
                continue;
            }
            if (v == null || !v.portal.equals(in.id())) {
                v = new Visit(in.id());
                visits.put(p.getUniqueId(), v);
                if (p.hasPermission(WayportPlugin.PERMISSION)) gate.tell(p, "portal-enter");
                else gate.tell(p, "portal-no-permission");
                continue;
            }
            if (v.started || !p.hasPermission(WayportPlugin.PERMISSION)) continue;
            if (v.still.look(at.getX(), at.getY(), at.getZ())) {
                v.started = true;
                gate.request(p, true);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        visits.remove(event.getPlayer().getUniqueId());
    }

    // --- The look ------------------------------------------------------------------------------------

    /**
     * A tall ring of dark purple beads with a thinner ring of pale sea-glass beads just inside it, lit at full
     * brightness so it reads at night, and a label above. Particles drift inward from the rim: the same slow
     * pull toward the middle at all times. Nothing flashes, spins or pulses.
     */
    private static final double RING_RX = 1.15, RING_RY = 1.7, CENTER_Y = 1.75;
    private static final int OUTER_BEADS = 28, INNER_BEADS = 22;

    private void ensureBuilt(PortalSpec spec) {
        World world = Bukkit.getWorld(spec.world());
        if (world == null) return;
        if (!world.isChunkLoaded(((int) Math.floor(spec.x())) >> 4, ((int) Math.floor(spec.z())) >> 4)) return;
        List<Entity> have = visuals.get(spec.id());
        if (have != null && !have.isEmpty() && have.stream().allMatch(Entity::isValid)) return;
        discard(spec.id());
        List<Entity> made = new ArrayList<>();
        float yaw = spec.facing() * 90f;
        Location base = new Location(world, spec.x(), spec.y(), spec.z(), yaw, 0f);
        for (int i = 0; i < OUTER_BEADS; i++) made.add(bead(base, Material.CRYING_OBSIDIAN, RING_RX, RING_RY, 2 * Math.PI * i / OUTER_BEADS, OUTER_BEADS, 0.3f, 0.5f));
        for (int i = 0; i < INNER_BEADS; i++) made.add(bead(base, Material.SEA_LANTERN, RING_RX - 0.28, RING_RY - 0.28, 2 * Math.PI * (i + 0.5) / INNER_BEADS, INNER_BEADS, 0.14f, 0.2f));
        made.add(label(base));
        visuals.put(spec.id(), made);
    }

    /** One bead on an ellipse, turned to lie along it. u runs along the portal's plane, v up. */
    private Entity bead(Location base, Material block, double rx, double ry, double angle, int beads, float width, float depth) {
        double u = Math.cos(angle) * rx, v = CENTER_Y + Math.sin(angle) * ry;
        double tu = -Math.sin(angle) * rx, tv = Math.cos(angle) * ry; // the way the ring runs here
        float turn = (float) Math.atan2(tv, tu);
        // Long enough to touch its neighbours, so the ring looks drawn and not dotted.
        float len = (float) ((2 * Math.PI / beads) * Math.hypot(tu, tv) * 1.08);
        Quaternionf rotation = new Quaternionf(new AxisAngle4f(turn, 0f, 0f, 1f));
        Vector3f scale = new Vector3f(len, width, depth);
        // The block model runs 0 to 1 on each axis: move it so its middle sits on the point.
        Vector3f half = new Vector3f(scale).mul(0.5f);
        rotation.transform(half);
        Vector3f translation = new Vector3f((float) u, (float) v, 0f).sub(half);
        BlockDisplay d = base.getWorld().spawn(base, BlockDisplay.class, e -> {
            e.setBlock(block.createBlockData());
            e.setTransformation(new Transformation(translation, rotation, scale, new Quaternionf()));
            e.setBrightness(new Display.Brightness(15, 15));
            e.setViewRange(1.5f);
            common(e);
        });
        return d;
    }

    private Entity label(Location base) {
        Location at = base.clone().add(0, CENTER_Y + RING_RY + 0.45, 0);
        return base.getWorld().spawn(at, TextDisplay.class, e -> {
            e.text(Component.empty().append(MiniMessage.miniMessage().deserialize(settings.destinationName()))
                    .append(Component.newline()).append(MiniMessage.miniMessage().deserialize(settings.message("portal-label"))));
            e.setBillboard(Display.Billboard.VERTICAL);
            e.setBackgroundColor(Color.fromARGB(110, 20, 10, 40));
            e.setShadowed(true);
            e.setSeeThrough(false);
            e.setViewRange(1.5f);
            common(e);
        });
    }

    private static void common(Display e) {
        e.setPersistent(false);
        e.setGravity(false);
        e.setInvulnerable(true);
        e.addScoreboardTag(TAG);
    }

    /** A few particles each half second, drifting toward the middle. Only where someone is near enough to see them. */
    private void drift(PortalSpec s) {
        World world = Bukkit.getWorld(s.world());
        if (world == null || world.getPlayerCount() == 0) return;
        double ux, uz;
        // Along the portal's plane in world terms.
        if (s.facing() == 0 || s.facing() == 2) {
            ux = 1;
            uz = 0;
        } else {
            ux = 0;
            uz = 1;
        }
        Location mid = new Location(world, s.x(), s.y() + CENTER_Y, s.z());
        boolean near = false;
        for (Player p : world.getPlayers()) if (p.getLocation().distanceSquared(mid) < 40 * 40) near = true;
        if (!near) return;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < 6; i++) {
            double a = r.nextDouble(2 * Math.PI), f = 0.35 + 0.6 * Math.sqrt(r.nextDouble());
            double u = Math.cos(a) * (RING_RX - 0.3) * f, v = Math.sin(a) * (RING_RY - 0.3) * f;
            world.spawnParticle(Particle.REVERSE_PORTAL, mid.getX() + ux * u, mid.getY() + v, mid.getZ() + uz * u, 0, -ux * u * 0.04, -v * 0.04, -uz * u * 0.04, 1.0);
        }
        double a = r.nextDouble(2 * Math.PI), u = Math.cos(a) * 0.7, v = Math.sin(a) * 1.2;
        world.spawnParticle(Particle.END_ROD, mid.getX() + ux * u, mid.getY() + v, mid.getZ() + uz * u, 0, 0, 0.02, 0, 1.0);
    }
}
