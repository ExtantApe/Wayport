package com.extantape.returngate;

import java.util.List;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

/** Everything read from config.yml, checked once at startup. */
record Settings(
        String destinationName,
        String host,
        int port,
        String checkHost,
        int checkPort,
        int checkTimeoutMs,
        String commandName,
        List<String> aliases,
        int countdownSeconds,
        boolean sounds,
        Map<String, String> messages) {

    static Settings from(FileConfiguration config) {
        String host = config.getString("destination.host", "").trim();
        int port = config.getInt("destination.port", 25565);
        String checkHost = config.getString("destination.check-host", "").trim();
        int checkPort = config.getInt("destination.check-port", 0);
        String name = config.getString("command.name", "returngate").trim().toLowerCase(java.util.Locale.ROOT);
        if (name.startsWith("/")) name = name.substring(1);
        if (name.isEmpty()) name = "returngate";
        List<String> aliases = config.getStringList("command.aliases").stream()
                .map(a -> a.trim().toLowerCase(java.util.Locale.ROOT))
                .map(a -> a.startsWith("/") ? a.substring(1) : a)
                .filter(a -> !a.isEmpty())
                .distinct()
                .toList();
        Map<String, String> messages = new java.util.HashMap<>();
        ConfigurationSection section = config.getConfigurationSection("messages");
        ConfigurationSection defaults = config.getDefaults() == null ? null : config.getDefaults().getConfigurationSection("messages");
        for (ConfigurationSection s : new ConfigurationSection[] {defaults, section}) {
            if (s == null) continue;
            for (String key : s.getKeys(false)) messages.put(key, s.getString(key, ""));
        }
        return new Settings(
                config.getString("destination.name", "the other server"),
                host,
                port,
                checkHost.isEmpty() ? host : checkHost,
                checkPort > 0 ? checkPort : port,
                Math.max(250, config.getInt("destination.check-timeout-ms", 3000)),
                name,
                aliases,
                Math.max(1, config.getInt("countdown-seconds", 5)),
                config.getBoolean("sounds", true),
                Map.copyOf(messages));
    }

    /** Null when the destination can be used, otherwise why not. */
    String problem() {
        if (host.isEmpty()) return "destination.host is empty";
        if (port < 1 || port > 65535) return "destination.port " + port + " isn't a port";
        if (checkPort < 1 || checkPort > 65535) return "destination.check-port " + checkPort + " isn't a port";
        return null;
    }

    String message(String key) {
        return messages.getOrDefault(key, "");
    }
}
