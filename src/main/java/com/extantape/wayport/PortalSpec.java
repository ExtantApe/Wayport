package com.extantape.wayport;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Where one portal stands. Pure data and geometry, so it can be tested without a server.
 *
 * <p>{@code facing} is the way the portal's front looks: 0 south (+z), 1 west (-x), 2 north (-z), 3 east (+x),
 * the same quarter turns as a player's yaw divided by 90. x, y and z are the middle of the portal's foot.
 */
record PortalSpec(String id, String world, double x, double y, double z, int facing) {
    /** Half the width of the walk-in space, in blocks, along the portal's plane. */
    static final double HALF_WIDTH = 1.0;
    /** Half the depth of the walk-in space, front to back. */
    static final double HALF_DEPTH = 0.75;
    /** Height of the walk-in space above the foot. */
    static final double HEIGHT = 3.2;

    static final String[] FACING_NAMES = {"south", "west", "north", "east"};

    String facingName() {
        return FACING_NAMES[facing];
    }

    /** The portal turns to face a player who stands where {@code yaw} says they look: it faces back at them. */
    static int facingTowardsViewer(float yaw) {
        int quarter = Math.floorMod(Math.round(yaw / 90f), 4);
        return (quarter + 2) % 4;
    }

    /** True when a player's feet at this point are inside the walk-in space. */
    boolean contains(double px, double py, double pz) {
        double dx = px - x, dz = pz - z;
        boolean alongX = facing == 0 || facing == 2; // front looks along z, so the plane runs along x
        double across = alongX ? dx : dz;
        double depth = alongX ? dz : dx;
        return Math.abs(across) <= HALF_WIDTH && Math.abs(depth) <= HALF_DEPTH && py >= y - 0.5 && py <= y + HEIGHT;
    }

    double distanceSquared(double px, double py, double pz) {
        double dx = px - x, dy = py - y, dz = pz - z;
        return dx * dx + dy * dy + dz * dz;
    }

    /** The saved form of a list of portals. */
    static String write(List<PortalSpec> portals) {
        YamlConfiguration y = new YamlConfiguration();
        List<java.util.Map<String, Object>> list = new ArrayList<>();
        for (PortalSpec p : portals) {
            java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("id", p.id);
            m.put("world", p.world);
            m.put("x", p.x);
            m.put("y", p.y);
            m.put("z", p.z);
            m.put("facing", p.facing);
            list.add(m);
        }
        y.set("portals", list);
        return y.saveToString();
    }

    /** Reads what {@link #write} saved. Entries that can't be read are skipped, and counted in {@code skipped[0]}. */
    static List<PortalSpec> read(String text, int[] skipped) throws org.bukkit.configuration.InvalidConfigurationException {
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString(text);
        List<PortalSpec> out = new ArrayList<>();
        for (java.util.Map<?, ?> m : y.getMapList("portals")) {
            try {
                String id = String.valueOf(m.get("id"));
                String world = String.valueOf(m.get("world"));
                double x = ((Number) m.get("x")).doubleValue(), py = ((Number) m.get("y")).doubleValue(), z = ((Number) m.get("z")).doubleValue();
                int facing = ((Number) m.get("facing")).intValue();
                if (id.equals("null") || world.equals("null") || facing < 0 || facing > 3 || out.stream().anyMatch(p -> p.id.equals(id))) throw new IllegalArgumentException();
                out.add(new PortalSpec(id, world, x, py, z, facing));
            } catch (RuntimeException e) {
                skipped[0]++;
            }
        }
        return out;
    }

    static String nextId(List<PortalSpec> portals) {
        int max = 0;
        for (PortalSpec p : portals) {
            try {
                max = Math.max(max, Integer.parseInt(p.id));
            } catch (NumberFormatException ignored) {
                // A hand-edited id: leave it alone.
            }
        }
        return Integer.toString(max + 1);
    }

}
