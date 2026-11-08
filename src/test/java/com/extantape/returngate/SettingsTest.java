package com.extantape.returngate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class SettingsTest {

    private static YamlConfiguration defaults() {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(
                SettingsTest.class.getResourceAsStream("/config.yml"), StandardCharsets.UTF_8));
    }

    private static YamlConfiguration withDefaults(String yaml) throws Exception {
        YamlConfiguration c = new YamlConfiguration();
        c.loadFromString(yaml);
        c.setDefaults(defaults());
        return c;
    }

    @Test
    void theShippedConfigIsNotSetUpUntilAHostIsGiven() {
        Settings s = Settings.from(defaults());
        assertNotNull(s.problem());
        assertEquals("returngate", s.commandName());
        assertEquals(List.of(), s.aliases());
        assertEquals(5, s.countdownSeconds());
    }

    @Test
    void everyMessageKeyTheCodeUsesIsInTheShippedConfig() {
        Settings s = Settings.from(defaults());
        for (String key : List.of("starting", "countdown", "checking", "sending", "already-counting", "cancelled-moved",
                "cancelled-damaged", "cancelled-effect", "cancelled-teleported", "cancelled-shutdown", "offline",
                "not-set-up", "not-set-up-admin", "players-only")) {
            assertFalse(s.message(key).isEmpty(), key);
        }
    }

    @Test
    void commandNamesAreTidied() throws Exception {
        Settings s = Settings.from(withDefaults("""
                destination: {host: 127.0.0.1, port: 25618}
                command: {name: "/Home", aliases: ["/Back", " back ", ""]}
                """));
        assertNull(s.problem());
        assertEquals("home", s.commandName());
        assertEquals(List.of("back"), s.aliases());
    }

    @Test
    void theCheckAddressFallsBackToTheDestination() throws Exception {
        Settings s = Settings.from(withDefaults("destination: {host: 127.0.0.1, port: 25618}"));
        assertEquals("127.0.0.1", s.checkHost());
        assertEquals(25618, s.checkPort());
        Settings t = Settings.from(withDefaults("destination: {host: play.example.com, port: 25565, check-host: 10.0.0.2, check-port: 25570}"));
        assertEquals("10.0.0.2", t.checkHost());
        assertEquals(25570, t.checkPort());
    }

    @Test
    void badPortsAreProblems() throws Exception {
        assertNotNull(Settings.from(withDefaults("destination: {host: 127.0.0.1, port: 0}")).problem());
        assertNotNull(Settings.from(withDefaults("destination: {host: 127.0.0.1, port: 70000}")).problem());
    }

    @Test
    void anEmptyMessageStaysEmpty() throws Exception {
        assertTrue(Settings.from(withDefaults("messages: {starting: \"\"}")).message("starting").isEmpty());
    }

    @Test
    void headTurnsAndTinyDriftAreNotMoving() {
        World w = world();
        Location start = new Location(w, 10.5, 64, 10.5, 0, 0);
        assertFalse(Gate.moved(start, new Location(w, 10.5, 64, 10.5, 170, -40)));
        assertFalse(Gate.moved(start, new Location(w, 10.55, 64, 10.5)));
        assertTrue(Gate.moved(start, new Location(w, 10.75, 64, 10.5)));
        assertTrue(Gate.moved(start, new Location(w, 10.5, 64.5, 10.5)));
        assertTrue(Gate.moved(start, new Location(world(), 10.5, 64, 10.5)));
    }

    private static World world() {
        return (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[] {World.class}, (p, m, a) ->
                switch (m.getName()) {
                    case "equals" -> p == a[0];
                    case "hashCode" -> System.identityHashCode(p);
                    case "toString" -> "world";
                    default -> null;
                });
    }
}
