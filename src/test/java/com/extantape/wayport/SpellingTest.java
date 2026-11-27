package com.extantape.wayport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/** What players and server owners read is in US spelling: traveling, canceled, color, license. */
class SpellingTest {

    private static final List<String> UK = List.of("travell", "cancell", "colour", "licence", "behaviour", "favour");
    private static final List<String> RESOURCES = List.of("/config.yml", "/paper-plugin.yml");

    private static List<String> found(String where, String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        return UK.stream().filter(lower::contains).map(word -> where + " has \"" + word + "\"").toList();
    }

    private static String resource(String name) throws Exception {
        try (InputStream in = SpellingTest.class.getResourceAsStream(name)) {
            assertNotNull(in, name + " is missing from the jar's resources");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** A key such as cancelled-moved keeps its spelling, because servers' own configs already use it. */
    private static String withoutKey(String line) {
        return line.replaceFirst("^\\s*[A-Za-z0-9_.-]+:", "");
    }

    @Test
    void everyDefaultMessageUsesUsSpelling() throws Exception {
        Map<String, String> messages = Settings.from(YamlConfiguration.loadConfiguration(new InputStreamReader(
                SpellingTest.class.getResourceAsStream("/config.yml"), StandardCharsets.UTF_8))).messages();
        assertFalse(messages.isEmpty(), "the shipped config has no messages to check");
        List<String> problems = new ArrayList<>();
        messages.forEach((key, text) -> problems.addAll(found("messages." + key, text)));
        assertEquals(List.of(), problems.stream().sorted().toList());
    }

    @Test
    void theResourceFilesUseUsSpellingOutsideTheirKeys() throws Exception {
        List<String> problems = new ArrayList<>();
        for (String name : RESOURCES) {
            String[] lines = resource(name).split("\n");
            for (int i = 0; i < lines.length; i++) problems.addAll(found(name + " line " + (i + 1), withoutKey(lines[i])));
        }
        assertEquals(List.of(), problems);
    }

    @Test
    void theCheckCatchesUkSpellingInTextButNotInAKey() {
        assertEquals(List.of("x has \"cancell\""), found("x", withoutKey("  starting: \"Return Cancelled\"")));
        assertEquals(List.of(), found("x", withoutKey("  cancelled-moved: \"Return canceled\"")));
    }
}
