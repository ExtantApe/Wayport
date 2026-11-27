package com.extantape.wayport;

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
        assertEquals("wayport", s.commandName());
        assertEquals(List.of(), s.aliases());
        assertEquals(5, s.countdownSeconds());
    }

    @Test
    void everyMessageKeyTheCodeUsesIsInTheShippedConfig() {
        Settings s = Settings.from(defaults());
        for (String key : List.of("starting", "countdown", "checking", "sending", "already-counting", "cancelled-moved",
                "cancelled-damaged", "cancelled-effect", "cancelled-teleported", "cancelled-shutdown", "offline", "no-longer-open",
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

    @Test
    void noPassSectionMeansNoPass() throws Exception {
        Settings s = Settings.from(withDefaults("destination: {host: 127.0.0.1, port: 25618}\n"));
        assertFalse(s.pass().configured());
        assertNull(s.problem());
        assertFalse(Settings.from(defaults()).pass().configured());
    }

    @Test
    void aPassSectionNeedsAServerAndAKeyFile() throws Exception {
        Settings ok = Settings.from(withDefaults("""
                destination:
                  host: 127.0.0.1
                  pass: {server: " arrival-test ", key-file: Waystation/transfer.key}
                """));
        assertTrue(ok.pass().configured());
        assertEquals("arrival-test", ok.pass().server());
        assertEquals("Waystation/transfer.key", ok.pass().keyFile());
        assertNull(ok.problem());

        assertNotNull(Settings.from(withDefaults("destination: {host: h, pass: {key-file: k}}")).problem());
        assertNotNull(Settings.from(withDefaults("destination: {host: h, pass: {server: s}}")).problem());
        assertNotNull(Settings.from(withDefaults("destination: {host: h, pass: true}")).problem());
        assertNull(Settings.from(withDefaults("destination: {host: h, pass: false}")).problem());
    }

    @Test
    void theClosedMessageIsInTheShippedConfig() {
        assertFalse(Settings.from(defaults()).message("closed").isEmpty());
    }

    @Test
    void everyPortalMessageKeyIsInTheShippedConfig() {
        Settings s = Settings.from(defaults());
        for (String key : List.of("usage", "portal-look-at-ground", "portal-placed", "portal-cant-place", "portal-removed",
                "portal-cant-remove", "portal-none-near", "portal-unknown", "portal-list-empty", "portal-list-line",
                "portal-label", "portal-enter", "portal-no-permission", "starting-portal", "countdown-portal",
                "cancelled-moved-portal", "cancelled-damaged-portal", "cancelled-effect-portal",
                "cancelled-teleported-portal", "cancelled-shutdown-portal", "offline-portal")) {
            assertFalse(s.message(key).isEmpty(), key);
        }
        assertEquals(20, s.maxPortals());
        assertTrue(s.particles());
    }

    @Test
    void portalWordingNeverNamesAPlayer() {
        // Portal messages are sent to one player or to admins, but none should ever carry a name placeholder.
        Settings s = Settings.from(defaults());
        for (var e : s.messages().entrySet()) {
            assertFalse(e.getValue().toLowerCase().contains("<player"), e.getKey());
            assertFalse(e.getValue().toLowerCase().contains("<name>"), e.getKey());
        }
    }
}
