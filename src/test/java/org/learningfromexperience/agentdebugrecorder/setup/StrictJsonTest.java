package org.learningfromexperience.agentdebugrecorder.setup;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StrictJsonTest {

    @Test
    @DisplayName("SET-11: order, big numbers, decimals and Unicode survive a read and write")
    void keepsEverything() throws StrictJson.Problem {
        String text = "{\"z\":1,\"a\":12345678901234567890123,\"d\":1.50,\"e\":-0.5e-3,\"u\":\"\u0915\u0932\u0915\u0924\u094d\u0924\u093e \u2713\","
                + "\"n\":null,\"t\":true,\"f\":false,\"list\":[],\"obj\":{}}";
        Map<String, Object> value = StrictJson.asObject(StrictJson.parse(text));
        assertEquals(List.of("z", "a", "d", "e", "u", "n", "t", "f", "list", "obj"), List.copyOf(value.keySet()));
        assertEquals(new BigDecimal("12345678901234567890123"), value.get("a"));
        assertEquals("1.50", value.get("d").toString(), "trailing zero kept");
        assertNull(value.get("n"));
        Object again = StrictJson.parse(StrictJson.write(value));
        assertEquals(StrictJson.write(value), StrictJson.write(again), "writing is stable");
        assertTrue(StrictJson.write(value).contains("\"\u0915\u0932\u0915\u0924\u094d\u0924\u093e \u2713\""), "Unicode written as is");
    }

    @Test
    @DisplayName("Escapes are read, and written so the file stays valid")
    void escapes() throws StrictJson.Problem {
        Object value = StrictJson.parse("\"a\\\"b\\\\c\\/d\\n\\t\\u00e9\\u2028\"");
        assertEquals("a\"b\\c/d\n\t\u00e9\u2028", value);
        assertEquals("\"a\\\"b\\\\c/d\\n\\t\u00e9\\u2028\"\n", StrictJson.write(value));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"a\":1,}",                 // trailing comma
            "[1,]",                       // trailing comma
            "{\"a\":1,\"a\":2}",          // duplicate key
            "// comment\n{}",             // comment
            "{'a':1}",                    // single quotes
            "{a:1}",                      // bare key
            "{\"a\":01}",                 // leading zero
            "{\"a\":1.}",                 // bad number
            "{\"a\":.5}",                 // bad number
            "{\"a\":NaN}",                // not JSON
            "{\"a\":\"x\ny\"}",           // raw line break in a string
            "{\"a\":\"\\x\"}",            // bad escape
            "{\"a\":tru}",                // bad literal
            "{} {}",                      // two values
            "{",                          // unfinished
            "\uFEFF{}",                   // byte order mark
            ""                            // empty
    })
    @DisplayName("SET-04: anything Claude Code itself would refuse is refused, with no exception other than Problem")
    void refusesNonStrictJson(String text) {
        assertThrows(StrictJson.Problem.class, () -> StrictJson.parse(text));
    }

    @Test
    @DisplayName("The problem says where, so the user can fix the file")
    void problemSaysWhere() {
        StrictJson.Problem problem = assertThrows(StrictJson.Problem.class, () -> StrictJson.parse("{\n  \"a\": 1,\n  \"a\": 2\n}"));
        assertTrue(problem.getMessage().contains("Duplicate key \"a\""), problem.getMessage());
        assertTrue(problem.getMessage().contains("line 3"), problem.getMessage());
    }

    @Test
    @DisplayName("Deep nesting is refused instead of overflowing the stack")
    void deepNesting() {
        String deep = "[".repeat(StrictJson.MAX_DEPTH + 10) + "]".repeat(StrictJson.MAX_DEPTH + 10);
        assertThrows(StrictJson.Problem.class, () -> StrictJson.parse(deep));
    }

    @Test
    @DisplayName("Writing: two-space indent, empty containers short, line break at the end")
    void writesReadableJson() throws StrictJson.Problem {
        assertEquals("{\n  \"a\": [\n    1,\n    {}\n  ],\n  \"b\": []\n}\n",
                StrictJson.write(StrictJson.parse("{\"a\":[1,{}],\"b\":[]}")));
    }
}
