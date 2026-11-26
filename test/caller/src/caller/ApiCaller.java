package caller;

import com.extantape.wayport.api.WayportApi;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Test-only plugin for test/api.mjs. It stands in for a plugin that offers its own way into Wayport: each console
 * command makes one API call and logs the answer on a line starting APITEST. The console has every right, so a
 * refusal here proves the answer came from the player's own rights. {@code grant} and {@code revoke} stand in for a
 * permissions plugin, giving one player wayport.use and nothing else.
 */
public final class ApiCaller extends JavaPlugin {
    private final Map<UUID, PermissionAttachment> granted = new HashMap<>();

    @Override
    public void onEnable() {
        registerCommand("apitest", "Test-only: calls Wayport's API.", List.of(), new BasicCommand() {
            @Override
            public void execute(CommandSourceStack source, String[] args) {
                run(args);
            }

            @Override
            public String permission() {
                return "apicaller.use"; // nobody holds it but the console and ops
            }
        });
    }

    private void run(String[] args) {
        String what = args.length > 0 ? args[0] : "";
        WayportApi api = Bukkit.getServicesManager().load(WayportApi.class);
        if (what.equals("version")) {
            getLogger().info("APITEST version " + (api == null ? "no-service" : api.apiVersion()));
            return;
        }
        Player player = args.length > 1 ? Bukkit.getPlayerExact(args[1]) : null;
        if (player == null) {
            getLogger().info("APITEST " + what + " no-such-player");
            return;
        }
        switch (what) {
            case "access" -> getLogger().info("APITEST access " + player.getName() + " " + (api == null ? "no-service" : api.access(player) + " mayUse=" + api.mayUse(player)));
            case "send" -> getLogger().info("APITEST send " + player.getName() + " " + (api == null ? "no-service" : api.send(player)));
            case "reflect" -> getLogger().info("APITEST reflect " + player.getName() + " " + byName(player));
            case "offthread" -> Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
                String answer;
                try {
                    answer = "answered " + api.send(player);
                } catch (IllegalStateException e) {
                    answer = "refused";
                }
                getLogger().info("APITEST offthread " + player.getName() + " " + answer);
            });
            case "grant" -> {
                granted.computeIfAbsent(player.getUniqueId(), _ -> player.addAttachment(this)).setPermission("wayport.use", true);
                player.updateCommands();
                getLogger().info("APITEST grant " + player.getName() + " use=" + player.hasPermission("wayport.use") + " admin=" + player.hasPermission("wayport.admin") + " op=" + player.isOp());
            }
            case "revoke" -> {
                PermissionAttachment a = granted.remove(player.getUniqueId());
                if (a != null) player.removeAttachment(a);
                getLogger().info("APITEST revoke " + player.getName() + " use=" + player.hasPermission("wayport.use"));
            }
            default -> getLogger().info("APITEST unknown " + what);
        }
    }

    /** The way a plugin that doesn't link against Wayport finds and calls the API: by name, through reflection. */
    private String byName(Player player) {
        try {
            for (Class<?> type : Bukkit.getServicesManager().getKnownServices()) {
                if (!type.getName().equals("com.extantape.wayport.api.WayportApi")) continue;
                RegisteredServiceProvider<?> r = Bukkit.getServicesManager().getRegistration(type);
                if (r == null) return "no-provider";
                Method version = type.getMethod("apiVersion"), mayUse = type.getMethod("mayUse", Player.class);
                return "by " + r.getPlugin().getName() + " version " + version.invoke(r.getProvider()) + " mayUse=" + mayUse.invoke(r.getProvider(), player);
            }
            return "no-service";
        } catch (ReflectiveOperationException e) {
            return "failed " + e.getClass().getSimpleName();
        }
    }
}
