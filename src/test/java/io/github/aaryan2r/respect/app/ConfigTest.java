package io.github.aaryan2r.respect.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.logging.Level;
import org.junit.jupiter.api.Test;

class ConfigTest {
    @Test
    void parseDefaults() {
        Config config = Config.parse(new String[0]);

        assertEquals("127.0.0.1", config.bind());
        assertEquals(6380, config.port());
        assertEquals(Path.of("data", "respect.aof"), config.aofFile());
        assertEquals("everysec", config.fsyncPolicy());
        assertTrue(config.aofEnabled());
        assertEquals(1000, config.maxClients());
        assertEquals(Level.INFO, config.logLevel());
        assertFalse(config.cli());
    }

    @Test
    void parseServerAndCliOptions() {
        Config config = Config.parse(new String[] {
                "--bind", "0.0.0.0", "--port", "6390", "--no-aof",
                "--fsync", "ALWAYS", "--max-clients", "25", "--log-level", "FINE",
                "--cli", "--host", "localhost", "SET", "key", "value"
        });

        assertEquals("0.0.0.0", config.bind());
        assertEquals(6390, config.port());
        assertFalse(config.aofEnabled());
        assertEquals("always", config.fsyncPolicy());
        assertEquals(25, config.maxClients());
        assertEquals(Level.FINE, config.logLevel());
        assertTrue(config.cli());
        assertEquals("localhost", config.host());
        assertEquals(List.of("SET", "key", "value"), config.command());
    }

    @Test
    void invalidOptionsFailClearly() {
        assertEquals("--port must be an integer",
                assertThrows(IllegalArgumentException.class,
                        () -> Config.parse(new String[] {"--port", "abc"})).getMessage());
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> Config.parse(new String[] {"--fsync", "fast"})).getMessage().contains("always"));
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> Config.parse(new String[] {"--max-clients", "0"})).getMessage().contains("greater than zero"));
    }
}
