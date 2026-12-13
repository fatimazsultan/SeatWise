package com.seatwise.web;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Minimal JSON writer and parser for the local web UI. No external library needed. */
final class Json {

    private static final int UNICODE_DIGITS = 4;
    private static final int HEX_RADIX = 16;
    private static final int FIRST_PRINTABLE = 0x20;

    private final String text;
    private int pos;

    private Json(String text) {
        this.text = text;
    }

    static String write(Object value) {
        StringBuilder out = new StringBuilder();
        append(out, value);
        return out.toString();
    }

    static Object parse(String text) {
        if (text == null) {
            throw new IllegalArgumentException("Empty JSON body");
        }
        Json parser = new Json(text);
        parser.skipSpace();
        Object value = parser.readValue();
        parser.skipSpace();
        if (parser.pos != text.length()) {
            throw parser.fail("Unexpected trailing text");
        }
        return value;
    }

    private static void append(StringBuilder out, Object value) {
        if (value == null) {
            out.append("null");
        } else if (value instanceof String string) {
            appendString(out, string);
        } else if (value instanceof Number || value instanceof Boolean) {
            out.append(value);
        } else if (value instanceof Map<?, ?> map) {
            appendMap(out, map);
        } else if (value instanceof Iterable<?> items) {
            appendList(out, items);
        } else {
            appendString(out, value.toString());
        }
    }

    private static void appendMap(StringBuilder out, Map<?, ?> map) {
        out.append('{');
        boolean first = true;
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (!first) {
                out.append(',');
            }
            first = false;
            appendString(out, String.valueOf(entry.getKey()));
            out.append(':');
            append(out, entry.getValue());
        }
        out.append('}');
    }

    private static void appendList(StringBuilder out, Iterable<?> items) {
        out.append('[');
        boolean first = true;
        for (Object item : items) {
            if (!first) {
                out.append(',');
            }
            first = false;
            append(out, item);
        }
        out.append(']');
    }

    private static void appendString(StringBuilder out, String value) {
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < FIRST_PRINTABLE) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }

    private Object readValue() {
        if (pos >= text.length()) {
            throw fail("Unexpected end of JSON");
        }
        char c = text.charAt(pos);
        return switch (c) {
            case '{' -> readObject();
            case '[' -> readArray();
            case '"' -> readString();
            case 't' -> readLiteral("true", Boolean.TRUE);
            case 'f' -> readLiteral("false", Boolean.FALSE);
            case 'n' -> readLiteral("null", null);
            default -> readNumber();
        };
    }

    private Map<String, Object> readObject() {
        Map<String, Object> result = new LinkedHashMap<>();
        pos++;
        skipSpace();
        if (peek() == '}') {
            pos++;
            return result;
        }
        while (true) {
            skipSpace();
            if (peek() != '"') {
                throw fail("Expected a quoted key");
            }
            String key = readString();
            skipSpace();
            expect(':');
            skipSpace();
            result.put(key, readValue());
            skipSpace();
            if (peek() == ',') {
                pos++;
            } else {
                expect('}');
                return result;
            }
        }
    }

    private List<Object> readArray() {
        List<Object> result = new ArrayList<>();
        pos++;
        skipSpace();
        if (peek() == ']') {
            pos++;
            return result;
        }
        while (true) {
            skipSpace();
            result.add(readValue());
            skipSpace();
            if (peek() == ',') {
                pos++;
            } else {
                expect(']');
                return result;
            }
        }
    }

    private String readString() {
        pos++;
        StringBuilder out = new StringBuilder();
        while (pos < text.length()) {
            char c = text.charAt(pos++);
            if (c == '"') {
                return out.toString();
            }
            if (c == '\\') {
                out.append(readEscape());
            } else {
                out.append(c);
            }
        }
        throw fail("Unterminated string");
    }

    private char readEscape() {
        if (pos >= text.length()) {
            throw fail("Unterminated escape");
        }
        char c = text.charAt(pos++);
        return switch (c) {
            case 'n' -> '\n';
            case 'r' -> '\r';
            case 't' -> '\t';
            case 'b' -> '\b';
            case 'f' -> '\f';
            case '"', '\\', '/' -> c;
            case 'u' -> readUnicode();
            default -> throw fail("Bad escape \\" + c);
        };
    }

    private char readUnicode() {
        if (pos + UNICODE_DIGITS > text.length()) {
            throw fail("Bad unicode escape");
        }
        String hex = text.substring(pos, pos + UNICODE_DIGITS);
        pos += UNICODE_DIGITS;
        try {
            return (char) Integer.parseInt(hex, HEX_RADIX);
        } catch (NumberFormatException e) {
            throw fail("Bad unicode escape", e);
        }
    }

    private Object readLiteral(String literal, Object value) {
        if (!text.startsWith(literal, pos)) {
            throw fail("Unexpected token");
        }
        pos += literal.length();
        return value;
    }

    private Object readNumber() {
        int start = pos;
        while (pos < text.length() && "+-.eE0123456789".indexOf(text.charAt(pos)) >= 0) {
            pos++;
        }
        if (start == pos) {
            throw fail("Unexpected token");
        }
        String number = text.substring(start, pos);
        try {
            return number.contains(".") || number.contains("e") || number.contains("E")
                    ? (Object) Double.valueOf(number) : (Object) Long.valueOf(number);
        } catch (NumberFormatException e) {
            throw fail("Bad number " + number, e);
        }
    }

    private void skipSpace() {
        while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) {
            pos++;
        }
    }

    private char peek() {
        if (pos >= text.length()) {
            throw fail("Unexpected end of JSON");
        }
        return text.charAt(pos);
    }

    private void expect(char expected) {
        if (peek() != expected) {
            throw fail("Expected '" + expected + "'");
        }
        pos++;
    }

    private IllegalArgumentException fail(String message) {
        return fail(message, null);
    }

    private IllegalArgumentException fail(String message, Throwable cause) {
        return new IllegalArgumentException("Invalid JSON at position " + pos + ": " + message, cause);
    }
}
