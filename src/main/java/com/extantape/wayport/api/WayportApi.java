package com.extantape.wayport.api;

import org.bukkit.entity.Player;

/**
 * Wayport's API for other plugins: ask whether a player may travel to this server's destination, and start that
 * player's trip. It is for plugins that offer their own way in, such as a gate, a sign or a menu.
 *
 * <p><b>The player's own rights, always.</b> Every call is answered from the player's own {@code wayport.use}
 * permission and Wayport's own config. The calling plugin's rights, the console's and an operator's are never lent to
 * the player, and nothing here runs a command for anyone. A player Wayport would turn away at one of its portals is
 * turned away here too, so a caller can't open a way that Wayport itself keeps shut.
 *
 * <p><b>Getting it.</b> Wayport registers one instance with Bukkit's services manager while it is enabled, and takes
 * it away when it is disabled:
 *
 * <pre>{@code
 * WayportApi wayport = Bukkit.getServicesManager().load(WayportApi.class);
 * if (wayport == null || wayport.apiVersion() < 1) return; // no Wayport, or one too old: offer nothing
 * if (wayport.mayUse(player)) showTheWayIn(player);
 * }</pre>
 *
 * <p>Look it up each time instead of keeping it, so a Wayport that has been disabled is never called. A Paper plugin
 * that names these types lists Wayport in its {@code paper-plugin.yml} with {@code join-classpath: true}. A plugin
 * that would sooner not link against Wayport can find the service by this interface's name and call it by reflection.
 *
 * <p><b>Fail closed.</b> Treat a missing service, a version below the one you were written for, or anything other
 * than {@link Access#ALLOWED} as "show nothing".
 *
 * <p><b>Threads.</b> Call every method on the server's main thread. Off it, each one throws
 * {@link IllegalStateException}.
 *
 * <p><b>Versions.</b> {@link #apiVersion()} goes up by one whenever something is added. What an existing method
 * means doesn't change, and new values may be added to the enums, so handle values you don't know as a refusal.
 *
 * @since Wayport 0.5.0 (API version 1)
 */
public interface WayportApi {
    /** The API version this interface describes. Compare {@link #apiVersion()}, not this, at run time. */
    int VERSION = 1;

    /**
     * The API version of the running Wayport. Version 1 has every method on this interface.
     *
     * @return 1 or more
     */
    int apiVersion();

    /**
     * Whether this player may travel right now, by the checks Wayport makes at its own portals: Wayport has a
     * destination set up, and the player holds {@code wayport.use} themselves. It changes nothing and says nothing
     * to the player, so it is safe to call often, for example to decide whether to show them a way in.
     *
     * <p>{@link Access#ALLOWED} is not a promise that a trip will finish. The destination may be down, or a
     * destination that needs a pass may be closed. {@link #send(Player)} finds that out.
     *
     * @param player an online player
     * @return why not, or {@link Access#ALLOWED}
     * @throws NullPointerException if player is null
     * @throws IllegalStateException off the main thread
     */
    Access access(Player player);

    /**
     * Shorthand for {@code access(player) == Access.ALLOWED}.
     *
     * @param player an online player
     * @return true only when Wayport would let this player use one of its portals
     * @throws NullPointerException if player is null
     * @throws IllegalStateException off the main thread
     */
    default boolean mayUse(Player player) {
        return access(player) == Access.ALLOWED;
    }

    /**
     * Starts this player's trip, exactly as standing still in a Wayport portal does. Wayport checks the player's own
     * permission again, then runs its usual countdown: the seconds show in the action bar, and moving more than a
     * tenth of a block, taking damage, a harmful effect, a teleport, death or logging out cancels it and tells the
     * player why. At zero Wayport checks that the player still holds {@code wayport.use} and that the destination is
     * up, stores the arrival pass if one is configured, and
     * transfers the player. If the permission has gone or the destination is down, the player is told so and stays,
     * with nothing changed.
     *
     * <p>Call it once the player is standing still where you want them to wait: a player who is still walking
     * cancels the countdown with their next step. After a cancel, call it again only when the player asks again
     * (steps out and back in, clicks again), so a countdown never restarts by itself.
     *
     * <p>What the player is told: with {@link SendResult#STARTED} Wayport sends its own countdown and cancel
     * messages, which never name a command or another player. With {@link SendResult#CLOSED} it tells the player
     * the way is closed and logs the reason for admins. With every other result it tells the player nothing, so a
     * caller that hides its way in from players who may not use it gives nothing away.
     *
     * @param player an online player
     * @return what happened
     * @throws NullPointerException if player is null
     * @throws IllegalStateException off the main thread
     */
    SendResult send(Player player);

    /** Whether a player may travel. */
    enum Access {
        /** Wayport is set up and the player holds {@code wayport.use}. */
        ALLOWED,
        /** The player doesn't hold {@code wayport.use}, or isn't online. Wayport would turn them away at a portal. */
        NO_PERMISSION,
        /** Wayport's config has no usable destination yet, so nobody can travel. The console says what to fix. */
        NOT_SET_UP
    }

    /** What {@link WayportApi#send(Player)} did. Only {@link #STARTED} means a countdown began. */
    enum SendResult {
        /** A countdown began for the player. It may still be canceled, or end with the destination down. */
        STARTED,
        /** The player already has a countdown running. Nothing changed, and that countdown carries on. */
        ALREADY_COUNTING,
        /** Refused: the player doesn't hold {@code wayport.use}, or isn't online. They were told nothing. */
        NO_PERMISSION,
        /** Refused: Wayport has no usable destination. The player was told nothing. */
        NOT_SET_UP,
        /**
         * Refused: the destination needs an arrival pass and the shared key is missing or unsafe. The player was
         * told the way is closed and that nothing has changed, and the reason is in the server log.
         */
        CLOSED
    }
}
