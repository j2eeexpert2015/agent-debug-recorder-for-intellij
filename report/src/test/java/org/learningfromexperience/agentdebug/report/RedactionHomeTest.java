package org.learningfromexperience.agentdebug.report;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** REC-226: the user's home folder is not written into an IntelliJ recording's report. */
class RedactionHomeTest {

    @Test
    @DisplayName("RH-1: the home folder as %USERPROFILE% with backslashes, in a JSON string, with forward slashes; as ~ in Git Bash form and on Linux or macOS; a longer name kept")
    void hideHome() {
        String home = "C:\\Users\\alice";
        assertEquals("%USERPROFILE%\\AppData\\x.log", Redaction.hideHome("C:\\Users\\alice\\AppData\\x.log", home));
        assertEquals("\"%USERPROFILE%\\\\AppData\"", Redaction.hideHome("\"C:\\\\Users\\\\alice\\\\AppData\"", home), "inside the report's JSON");
        assertEquals("%USERPROFILE%/x", Redaction.hideHome("c:/users/ALICE/x", home), "case ignored");
        assertEquals("~/tmp", Redaction.hideHome("/c/Users/alice/tmp", home), "Git Bash");
        assertEquals("C:\\Users\\alice2\\x", Redaction.hideHome("C:\\Users\\alice2\\x", home), "another user's folder");
        assertEquals("~/x /home/ayanb", Redaction.hideHome("/home/ayan/x /home/ayanb", "/home/ayan/"));
        assertEquals("text", Redaction.hideHome("text", null));
    }

    @Test
    @DisplayName("RH-2 (REC-229): the user name as %USERNAME% (Windows) or $USER where it stands as a word; not inside another word; not a common or short name")
    void hideUser() {
        String home = "C:\\Users\\alice7";
        assertEquals("ShopFlowApplication using Java 21 started by %USERNAME% in C:\\All_Intellij_Projects",
                Redaction.hideUser("ShopFlowApplication using Java 21 started by alice7 in C:\\All_Intellij_Projects", home));
        assertEquals("-rw-r--r-- 1 %USERNAME% 197121 283 .gitignore", Redaction.hideUser("-rw-r--r-- 1 Alice7 197121 283 .gitignore", home), "case ignored");
        assertEquals("alice7x and xalice7 stay", Redaction.hideUser("alice7x and xalice7 stay", home), "only the whole word");
        assertEquals("started by $USER.", Redaction.hideUser("started by bob42.", "/home/bob42"));
        assertEquals("started by admin", Redaction.hideUser("started by admin", "C:\\Users\\admin"), "a common word stays");
        assertEquals("by bob", Redaction.hideUser("by bob", "/home/bob"), "a short name stays");
    }

    @Test
    @DisplayName("RH-3 (REC-278): a home folder cut in the middle of the user name is hidden too; another folder that is cut stays")
    void hideCutHome() {
        String home = "C:\\Users\\alice7";
        assertEquals("curl -o \"%USERPROFILE%\u2026", Redaction.hideHome("curl -o \"C:/Users/ali\u2026", home));
        assertEquals("%USERPROFILE%\u2026 %USERPROFILE%\u2026", Redaction.hideHome("C:\\Users\\alice7\u2026 C:\\\\Users\\\\a\u2026", home), "whole, and inside JSON");
        assertEquals("%USERPROFILE%... (12 more characters)", Redaction.hideHome("/c/Users/al... (12 more characters)", home));
        assertEquals("C:/Users/Pub\u2026 C:/Users/alb\u2026", Redaction.hideHome("C:/Users/Pub\u2026 C:/Users/alb\u2026", home));
        assertEquals("~\u2026", Redaction.hideHome("/home/ay\u2026", "/home/ayan"));
    }
}
