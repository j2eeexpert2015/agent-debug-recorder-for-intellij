package org.learningfromexperience.agentdebugrecorder.setup;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A strict JSON reader and writer for editing an agent's settings file without losing anything in it. Plain Java, no
 * dependencies, unit-tested without an IDE.
 *
 * <p>Strict, like Claude Code itself: no comments, no trailing commas, no byte order mark, no duplicate keys, no control
 * characters inside strings. Objects keep their key order ({@link LinkedHashMap}), arrays are {@link ArrayList}s,
 * numbers are {@link BigDecimal} (no precision lost), {@code true}/{@code false} are {@link Boolean}, {@code null} is
 * Java {@code null}. The report module's {@code Json} reader is lenient and turns numbers into {@code double}, which is
 * right for reading events but would change a user's file, hence this class.
 */
public final class StrictJson {

    /** Deeper nesting than this is refused, so a hostile file can't exhaust the stack. */
    static final int MAX_DEPTH = 200;

    /** Text that is not strict JSON; the message says what and where, never the file's content. */
    public static final class Problem extends Exception {
        public Problem(@NotNull String message) {
            super(message);
        }
    }

    private final String s;
    private int i;

    private StrictJson(String s) {
        this.s = s;
    }

    /** Parses one JSON value that takes up the whole text (surrounding whitespace allowed). */
    public static @Nullable Object parse(@NotNull String text) throws Problem {
        if (!text.isEmpty() && text.charAt(0) == '﻿')
            throw new Problem("The file starts with a byte order mark (BOM); save it as UTF-8 without BOM");
        StrictJson p = new StrictJson(text);
        p.ws();
        Object value = p.value(0);
        p.ws();
        if (p.i != p.s.length()) throw p.problem("Unexpected text after the JSON value");
        return value;
    }

    @SuppressWarnings("unchecked")
    static @Nullable Map<String, Object> asObject(@Nullable Object value) {
        return value instanceof Map<?, ?> m ? (Map<String, Object>) m : null;
    }

    @SuppressWarnings("unchecked")
    static @Nullable List<Object> asArray(@Nullable Object value) {
        return value instanceof List<?> l ? (List<Object>) l : null;
    }

    private Object value(int depth) throws Problem {
        if (depth > MAX_DEPTH) throw problem("Nested too deeply");
        if (i >= s.length()) throw problem("Unexpected end of text");
        char c = s.charAt(i);
        return switch (c) {
            case '{' -> object(depth);
            case '[' -> array(depth);
            case '"' -> string();
            case 't' -> literal("true", Boolean.TRUE);
            case 'f' -> literal("false", Boolean.FALSE);
            case 'n' -> literal("null", null);
            default -> {
                if (c == '-' || (c >= '0' && c <= '9')) yield number();
                throw problem("Unexpected character '" + printable(c) + "'");
            }
        };
    }

    private Map<String, Object> object(int depth) throws Problem {
        Map<String, Object> map = new LinkedHashMap<>();
        i++;
        ws();
        if (peek() == '}') {
            i++;
            return map;
        }
        while (true) {
            ws();
            if (peek() != '"') throw problem("Expected a key in double quotes");
            int keyAt = i;
            String key = string();
            if (map.containsKey(key)) {
                i = keyAt;
                throw problem("Duplicate key \"" + key + "\"");
            }
            ws();
            expect(':');
            ws();
            map.put(key, value(depth + 1));
            ws();
            char c = peek();
            if (c == ',') {
                i++;
                ws();
                if (peek() == '}') throw problem("Trailing comma");
                continue;
            }
            expect('}');
            return map;
        }
    }

    private List<Object> array(int depth) throws Problem {
        List<Object> list = new ArrayList<>();
        i++;
        ws();
        if (peek() == ']') {
            i++;
            return list;
        }
        while (true) {
            ws();
            list.add(value(depth + 1));
            ws();
            char c = peek();
            if (c == ',') {
                i++;
                ws();
                if (peek() == ']') throw problem("Trailing comma");
                continue;
            }
            expect(']');
            return list;
        }
    }

    private String string() throws Problem {
        expect('"');
        StringBuilder b = new StringBuilder();
        while (true) {
            if (i >= s.length()) throw problem("Unterminated string");
            char c = s.charAt(i++);
            if (c == '"') return b.toString();
            if (c < 0x20) {
                i--;
                throw problem("Control character inside a string");
            }
            if (c != '\\') {
                b.append(c);
                continue;
            }
            if (i >= s.length()) throw problem("Unterminated string");
            char e = s.charAt(i++);
            switch (e) {
                case '"' -> b.append('"');
                case '\\' -> b.append('\\');
                case '/' -> b.append('/');
                case 'b' -> b.append('\b');
                case 'f' -> b.append('\f');
                case 'n' -> b.append('\n');
                case 'r' -> b.append('\r');
                case 't' -> b.append('\t');
                case 'u' -> {
                    if (i + 4 > s.length()) throw problem("Bad \\u escape");
                    int code = 0;
                    for (int k = 0; k < 4; k++) {
                        int digit = Character.digit(s.charAt(i + k), 16);
                        if (digit < 0) throw problem("Bad \\u escape");
                        code = code * 16 + digit;
                    }
                    b.append((char) code);
                    i += 4;
                }
                default -> {
                    i--;
                    throw problem("Bad escape \\" + printable(e));
                }
            }
        }
    }

    private BigDecimal number() throws Problem {
        int start = i;
        if (peek() == '-') i++;
        if (peek() == '0') {
            i++;
        } else if (isDigit(peek())) {
            while (isDigit(peek())) i++;
        } else {
            throw problem("Bad number");
        }
        if (peek() == '.') {
            i++;
            if (!isDigit(peek())) throw problem("Bad number");
            while (isDigit(peek())) i++;
        }
        if (peek() == 'e' || peek() == 'E') {
            i++;
            if (peek() == '+' || peek() == '-') i++;
            if (!isDigit(peek())) throw problem("Bad number");
            while (isDigit(peek())) i++;
        }
        try {
            return new BigDecimal(s.substring(start, i));
        } catch (NumberFormatException | ArithmeticException e) {
            i = start;
            throw problem("Bad number");
        }
    }

    private Object literal(String word, Object value) throws Problem {
        if (!s.startsWith(word, i)) throw problem("Unexpected word");
        i += word.length();
        return value;
    }

    private void expect(char c) throws Problem {
        if (peek() != c) throw problem("Expected '" + c + "'");
        i++;
    }

    /** The character at the cursor, or 0 at the end. */
    private char peek() {
        return i < s.length() ? s.charAt(i) : 0;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    /** JSON whitespace only: space, tab, line feed, carriage return. */
    private void ws() {
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c != ' ' && c != '\t' && c != '\n' && c != '\r') return;
            i++;
        }
    }

    private Problem problem(String what) {
        int line = 1;
        int column = 1;
        for (int k = 0; k < Math.min(i, s.length()); k++) {
            if (s.charAt(k) == '\n') {
                line++;
                column = 1;
            } else {
                column++;
            }
        }
        return new Problem(what + " (line " + line + ", column " + column + ")");
    }

    private static String printable(char c) {
        return c < 0x20 || c == 0x7f ? String.format("\\u%04x", (int) c) : String.valueOf(c);
    }

    // ---------------------------------------------------------------- writing

    /** The value as JSON, indented with two spaces, ending with a line break. */
    public static @NotNull String write(@Nullable Object value) {
        StringBuilder b = new StringBuilder();
        write(b, value, 0);
        return b.append('\n').toString();
    }

    private static void write(StringBuilder b, Object value, int indent) {
        if (value == null) {
            b.append("null");
        } else if (value instanceof String text) {
            quote(b, text);
        } else if (value instanceof Boolean flag) {
            b.append(flag ? "true" : "false");
        } else if (value instanceof BigDecimal number) {
            b.append(number.toString());
        } else if (value instanceof Integer || value instanceof Long) {
            b.append(value);
        } else if (value instanceof Map<?, ?> map) {
            if (map.isEmpty()) {
                b.append("{}");
                return;
            }
            b.append("{\n");
            int n = 0;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                indent(b, indent + 1);
                quote(b, String.valueOf(entry.getKey()));
                b.append(": ");
                write(b, entry.getValue(), indent + 1);
                if (++n < map.size()) b.append(',');
                b.append('\n');
            }
            indent(b, indent);
            b.append('}');
        } else if (value instanceof List<?> list) {
            if (list.isEmpty()) {
                b.append("[]");
                return;
            }
            b.append("[\n");
            for (int k = 0; k < list.size(); k++) {
                indent(b, indent + 1);
                write(b, list.get(k), indent + 1);
                if (k + 1 < list.size()) b.append(',');
                b.append('\n');
            }
            indent(b, indent);
            b.append(']');
        } else {
            throw new IllegalArgumentException("Not a JSON value: " + value.getClass().getName());
        }
    }

    private static void indent(StringBuilder b, int level) {
        b.append("  ".repeat(level));
    }

    private static void quote(StringBuilder b, String text) {
        b.append('"');
        for (int k = 0; k < text.length(); k++) {
            char c = text.charAt(k);
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                case '\b' -> b.append("\\b");
                case '\f' -> b.append("\\f");
                default -> {
                    if (c < 0x20 || c == ' ' || c == ' ') b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
                }
            }
        }
        b.append('"');
    }
}
