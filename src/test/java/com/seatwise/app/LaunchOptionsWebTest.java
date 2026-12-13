package com.seatwise.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class LaunchOptionsWebTest {

    @Test
    void webFlagAndPortAreParsed() {
        Main.LaunchOptions options = Main.LaunchOptions.parse(new String[] {"--web", "--port", "9090", "--db", "x.db"});

        assertTrue(options.web());
        assertFalse(options.demo());
        assertEquals(9090, options.port());
        assertEquals(Path.of("x.db"), options.databaseFile());
    }

    @Test
    void portDefaultsWhenMissingOrInvalid() {
        assertEquals(8080, Main.LaunchOptions.parse(new String[] {"--web"}).port());
        assertEquals(8080, Main.LaunchOptions.parse(new String[] {"--web", "--port", "abc"}).port());
        assertEquals(8080, Main.LaunchOptions.parse(new String[] {"--web", "--port", "70000"}).port());
        assertFalse(Main.LaunchOptions.parse(new String[] {}).web());
    }
}
