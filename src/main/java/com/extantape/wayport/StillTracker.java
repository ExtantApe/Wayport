package com.extantape.wayport;

/**
 * Decides when someone standing in a portal has stopped moving. Walking through a portal never starts anything: they
 * have to stop inside it. That keeps a player running past from being sent by accident, and it means the countdown
 * starts from a spot they are standing still on.
 */
final class StillTracker {
    /** How far a player may drift between two looks and still count as still, in blocks. */
    static final double TOLERANCE = 0.1;
    /** How many looks in a row they must be still. At one look every two ticks, three is about a third of a second. */
    static final int LOOKS = 3;

    private double x, y, z;
    private int still;
    private boolean any;

    /** Feed it where the player is. True once they have been still for long enough. */
    boolean look(double nx, double ny, double nz) {
        if (any && distanceSquared(nx, ny, nz) <= TOLERANCE * TOLERANCE) {
            still++;
        } else {
            still = 0;
        }
        any = true;
        x = nx;
        y = ny;
        z = nz;
        return still >= LOOKS;
    }

    private double distanceSquared(double nx, double ny, double nz) {
        double dx = nx - x, dy = ny - y, dz = nz - z;
        return dx * dx + dy * dy + dz * dz;
    }
}
