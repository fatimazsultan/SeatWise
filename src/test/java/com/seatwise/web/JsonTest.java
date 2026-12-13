package com.seatwise.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class JsonTest {

    @Test
    void writesAndParsesNestedValuesAndEscapes() {
        Map<String, Object> source = new LinkedHashMap<>();
        source.put("text", "say \"hi\"\n\ttab \\ slash");
        source.put("count", 3L);
        source.put("flag", true);
        source.put("nothing", null);
        source.put("list", List.of("a", "b"));
        source.put("nested", Map.of("k", "v"));

        Object parsed = Json.parse(Json.write(source));

        assertEquals(source, parsed);
    }

    @Test
    void parsesNumbersLiteralsAndUnicodeEscapes() {
        Object parsed = Json.parse(" { \"a\": -12, \"b\": 1.5e2, \"c\": false, \"d\": \"\\u0041\\/\" } ");

        Map<?, ?> map = (Map<?, ?>) parsed;
        assertEquals(-12L, map.get("a"));
        assertEquals(150.0, map.get("b"));
        assertEquals(Boolean.FALSE, map.get("c"));
        assertEquals("A/", map.get("d"));
    }

    @Test
    void controlCharactersAreEscapedOnWrite() {
        assertEquals("\"a\\u0001b\"", Json.write("a\u0001b"));
    }

    @Test
    void emptyContainersRoundTrip() {
        assertEquals(Map.of(), Json.parse("{}"));
        assertEquals(List.of(), Json.parse("[ ]"));
    }

    @Test
    void malformedJsonIsRejected() {
        for (String bad : new String[] {"", "{", "{\"a\"}", "{\"a\":1,}", "[1,2", "\"open", "tru", "{\"a\":1} x",
            "\"bad\\q\"", "\"\\u12\"", "{1:2}", "-", "[1 2]"}) {
            assertThrows(IllegalArgumentException.class, () -> Json.parse(bad), "should reject: " + bad);
        }
        assertThrows(IllegalArgumentException.class, () -> Json.parse(null));
    }
}
