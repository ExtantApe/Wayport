package com.extantape.wayport;

import com.extantape.wayport.api.WayportApi;
import java.util.Objects;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * The service other plugins get. It holds no rights of its own: every answer comes from the player's own
 * {@code wayport.use} and this server's config, the same two things a portal checks.
 */
final class Api implements WayportApi {
    private final Settings settings;
    private final Gate gate;

    Api(Settings settings, Gate gate) {
        this.settings = settings;
        this.gate = gate;
    }

    @Override
    public int apiVersion() {
        return VERSION;
    }

    @Override
    public Access access(Player player) {
        check(player);
        return decide(settings.problem() == null, player.isOnline() && player.hasPermission(WayportPlugin.PERMISSION));
    }

    @Override
    public SendResult send(Player player) {
        check(player);
        // Asked again here, never taken from an earlier answer: the permission may have gone since the caller looked.
        return switch (access(player)) {
            case NOT_SET_UP -> SendResult.NOT_SET_UP;
            case NO_PERMISSION -> SendResult.NO_PERMISSION;
            case ALLOWED -> gate.request(player, true);
        };
    }

    /** The whole rule. Not set up comes first, so a server with no destination says the same to everyone. */
    static Access decide(boolean setUp, boolean holdsPermission) {
        if (!setUp) return Access.NOT_SET_UP;
        return holdsPermission ? Access.ALLOWED : Access.NO_PERMISSION;
    }

    private static void check(Player player) {
        Objects.requireNonNull(player, "player");
        if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("Call Wayport's API on the server's main thread");
    }
}
